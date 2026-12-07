package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.analysis.domain.AnalysisJobRepository;
import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.complaint.ComplaintService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Collectors;

/**
 * 토픽·군집 분석 작업의 요청과 조회, 유사 민원.
 * 민원 데이터는 complaint 모듈이 공개한 ComplaintService로만 가져온다 (Repository·JOIN 없음).
 *
 * <p>요청(request)에는 트랜잭션을 걸지 않는다. 작업을 저장하는 save()가 커밋된 뒤에 계산을 시작해야
 * 다른 스레드의 AnalysisRunner가 그 작업을 읽을 수 있기 때문이다.
 * 작업의 상태는 {@link AnalysisJobTransitions}로만 바꾼다 (계산 스레드가 동시에 바꿔도 서로 덮어쓰지 않게).
 */
@Service
public class AnalysisJobService implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(AnalysisJobService.class);

    /** 토픽 수를 주지 않았을 때의 값. 시연 민원 50건에서 반복 이슈(여권, 기초연금, 소상공인 등)가 가장 잘 나뉘었다. */
    static final int DEFAULT_TOPICS = 7;

    /**
     * 이보다 오래 PENDING·RUNNING으로 남은 작업은 멈춘 것으로 보고 FAILED로 바꾼다.
     * 정상이면 model-service 호출 제한 시간(analysis.timeout, 기본 30초)에 DB 시간을 조금 더한 만큼 안에 끝난다.
     * analysis.timeout은 이보다 넉넉히 짧은 90초까지만 받는다 ({@link AnalysisProperties#MAX_TIMEOUT}).
     */
    static final Duration STALE_AFTER = Duration.ofMinutes(2);

    private final AnalysisJobRepository jobRepository;
    private final AnalysisJobTransitions transitions;
    private final AnalysisRunner runner;
    private final ComplaintService complaintService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Autowired
    public AnalysisJobService(AnalysisJobRepository jobRepository, AnalysisJobTransitions transitions,
                              AnalysisRunner runner, ComplaintService complaintService, JsonMapper jsonMapper) {
        this(jobRepository, transitions, runner, complaintService, jsonMapper, Clock.systemDefaultZone());
    }

    /** 테스트에서 시각을 고정할 때 쓴다. */
    AnalysisJobService(AnalysisJobRepository jobRepository, AnalysisJobTransitions transitions, AnalysisRunner runner,
                       ComplaintService complaintService, JsonMapper jsonMapper, Clock clock) {
        this.jobRepository = jobRepository;
        this.transitions = transitions;
        this.runner = runner;
        this.complaintService = complaintService;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /**
     * 분석을 요청한다. 작업을 PENDING으로 저장하고 바로 돌려준다. 계산은 AnalysisRunner가 따로 돌린다.
     * 같은 종류의 분석이 이미 진행 중이면 새로 만들지 않고 그 작업을 돌려준다 (버튼을 여러 번 눌러도 한 번만 돈다).
     *
     * <p>synchronized: 요청 두 개가 동시에 와도 "진행 중인지 확인"과 "저장" 사이에 끼어들지 못하게 한다.
     * 서버가 한 대(모듈러 모놀리스)일 때만 맞다.
     *
     * @param nTopics TOPIC의 토픽 수. null이면 {@link #DEFAULT_TOPICS}
     * @param k       CLUSTER의 군집 수. null이면 model-service가 실루엣 점수로 고른다.
     */
    public synchronized AnalysisJobCreated request(Long userId, AnalysisType type, Integer nTopics, Integer k) {
        Optional<AnalysisJob> inProgress =
                jobRepository.findFirstByTypeAndStatusInOrderByIdDesc(type, AnalysisJobStatus.IN_PROGRESS);
        if (inProgress.isPresent()) {
            AnalysisJob running = inProgress.get();
            if (!isStale(running)) {
                return new AnalysisJobCreated(running.getId(), running.getStatus());
            }
            log.warn("분석 작업 {}이 {}분 넘게 끝나지 않아 FAILED로 바꾼다.", running.getId(), STALE_AFTER.toMinutes());
            failJob(running.getId(), "시간 안에 끝나지 않아 중단했습니다. 다시 요청해 주세요.");
        }

        AnalysisParams params = type == AnalysisType.TOPIC
                ? new AnalysisParams(nTopics != null ? nTopics : DEFAULT_TOPICS, null)
                : new AnalysisParams(null, k);
        AnalysisJob job = jobRepository.save(AnalysisJob.request(type, jsonMapper.writeValueAsString(params), userId));
        try {
            runner.run(job.getId());
        } catch (TaskRejectedException e) {
            log.warn("분석 작업 {}을 실행 대기열에 넣지 못해 FAILED로 바꾼다.", job.getId());
            failJob(job.getId(), "지금은 분석을 시작할 수 없습니다. 잠시 뒤 다시 요청해 주세요.");
            // 계산은 시작되지 않았으므로, 여기서 바꾸지 못했다면 다른 곳에서 이미 FAILED로 바꾼 것이다.
            return new AnalysisJobCreated(job.getId(), AnalysisJobStatus.FAILED);
        }
        return new AnalysisJobCreated(job.getId(), job.getStatus());
    }

    /**
     * @throws BusinessException 작업이 없으면 ANALYSIS_NOT_FOUND
     */
    public AnalysisJobView get(Long jobId) {
        return jobRepository.findById(jobId)
                .map(this::toView)
                .orElseThrow(() -> new BusinessException(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    /**
     * 이 종류에서 가장 최근에 끝난(DONE) 분석. 진행 중이거나 실패한 작업은 건너뛴다.
     *
     * @throws BusinessException 끝난 분석이 없으면 ANALYSIS_NOT_FOUND
     */
    public AnalysisJobView latest(AnalysisType type) {
        return jobRepository.findFirstByTypeAndStatusOrderByIdDesc(type, AnalysisJobStatus.DONE)
                .map(this::toView)
                .orElseThrow(() -> new BusinessException(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    /**
     * 가장 최근에 끝난 군집 분석에서 이 민원과 같은 군집의 비슷한 민원을 찾는다.
     *
     * @throws BusinessException 민원이 없으면 COMPLAINT_NOT_FOUND, 끝난 군집 분석이 없으면 ANALYSIS_NOT_FOUND
     */
    public SimilarComplaints similar(Long complaintId) {
        if (complaintService.getBriefs(List.of(complaintId)).isEmpty()) {
            throw new BusinessException(ErrorCode.COMPLAINT_NOT_FOUND);
        }
        AnalysisJob job = jobRepository.findFirstByTypeAndStatusOrderByIdDesc(AnalysisType.CLUSTER, AnalysisJobStatus.DONE)
                .orElseThrow(() -> new BusinessException(ErrorCode.ANALYSIS_NOT_FOUND));
        ClusterResult result = jsonMapper.readValue(job.getResult(), ClusterResult.class);

        Optional<ClusterResult.Assignment> assignment = result.assignmentOf(complaintId);
        if (assignment.isEmpty()) {
            return new SimilarComplaints(complaintId, job.getId(), job.getFinishedAt(), false,
                    notAnalyzedReason(result, complaintId), null, List.of(), List.of());
        }
        ClusterResult.Assignment found = assignment.get();
        if (found.cluster() == ClusterResult.NO_CLUSTER) {
            // 분석에는 들어 있었지만 명사가 없어 군집에 들지 못한 민원
            return new SimilarComplaints(complaintId, job.getId(), job.getFinishedAt(), true, null,
                    null, List.of(), List.of());
        }
        Map<Long, Double> similarity = found.similar().stream().collect(Collectors.toMap(
                ClusterResult.Neighbor::complaintId, ClusterResult.Neighbor::similarity, (first, second) -> first));
        List<Long> ids = found.similar().stream().map(ClusterResult.Neighbor::complaintId).toList();
        List<SimilarComplaints.Item> items = complaintService.getBriefs(ids).stream()
                .map(brief -> new SimilarComplaints.Item(brief.id(), brief.title(), brief.category(), brief.status(),
                        similarity.get(brief.id())))
                .toList();
        List<String> keywords = result.cluster(found.cluster()).map(ClusterResult.Cluster::keywords).orElse(List.of());
        return new SimilarComplaints(complaintId, job.getId(), job.getFinishedAt(), true, null, found.cluster(),
                keywords, items);
    }

    /**
     * 서버가 시작될 때, 지난 실행에서 끝나지 못한 작업(PENDING·RUNNING)을 모두 FAILED로 바꾼다.
     * 계산은 서버 안의 스레드에서 돌기 때문에 서버가 꺼지면 이어지지 않는다. 그대로 두면 계속 진행 중으로 보이고,
     * 같은 종류의 새 요청도 그 작업을 돌려받는다.
     *
     * <p>만든 시각을 비교하지 않고 진행 중인 작업을 모두 바꿔도 되는 이유:
     * <ul>
     *   <li>서버가 한 대(모듈러 모놀리스)라서, 진행 중인 작업은 모두 이 서버의 지난 실행이 돌리던 것이다.</li>
     *   <li>Spring이 싱글턴 빈을 모두 만든 직후, 내장 웹 서버가 요청을 받기 전에 이 메서드를 부른다
     *       (SmartInitializingSingleton). 그래서 이번 실행에서 요청된 작업은 아직 없다.</li>
     * </ul>
     * 예전처럼 서버 시작 시각과 비교하면, 서버의 시간대가 바뀌었을 때(예: 호스트는 KST, 컨테이너는 UTC) 끊긴 작업을 놓친다.
     * 서버를 여러 대 띄우면(MSA 전환 등) 다른 서버가 돌리는 작업까지 바꾸므로 그때 다시 정한다.
     *
     * <p>정리하다 실패해도(예: DB 오류) 서버는 그대로 뜨도록 경고 로그만 남긴다. 한 작업에서 실패해도 나머지 작업은 계속 정리한다.
     * 정리하지 못한 작업은 만든 시각에서 {@link #STALE_AFTER}가 지난 뒤 같은 종류의 요청이 오면 FAILED로 바뀐다.
     */
    @Override
    public void afterSingletonsInstantiated() {
        List<AnalysisJob> unfinished;
        try {
            unfinished = jobRepository.findByStatusIn(AnalysisJobStatus.IN_PROGRESS);
        } catch (RuntimeException e) {
            log.warn("지난 실행에서 끝나지 못한 분석 작업을 찾지 못했다. 서버는 그대로 시작한다.", e);
            return;
        }
        for (AnalysisJob job : unfinished) {
            log.warn("지난 실행에서 끝나지 못한 분석 작업 {}을 FAILED로 바꾼다.", job.getId());
            try {
                failJob(job.getId(), "서버가 다시 시작되어 분석이 중단되었습니다. 다시 요청해 주세요.");
            } catch (RuntimeException e) {
                log.warn("분석 작업 {}을 FAILED로 바꾸지 못했다. 서버는 그대로 시작한다.", job.getId(), e);
            }
        }
    }

    private boolean isStale(AnalysisJob job) {
        return job.getCreatedAt().isBefore(LocalDateTime.now(clock).minus(STALE_AFTER));
    }

    /** 진행 중인 작업을 FAILED로 바꾼다. 그사이 다른 곳에서 끝났으면 그대로 두고 경고만 남긴다. */
    private void failJob(Long jobId, String message) {
        if (!transitions.fail(jobId, failure(message))) {
            log.warn("분석 작업 {}이 없거나 이미 끝나서 FAILED로 바꾸지 않았다.", jobId);
        }
    }

    /**
     * 분석에 없던 민원의 이유. 분석은 그때 가장 최근에 등록된(id가 큰) 민원 analysis.max-complaints건만 보므로,
     * 분석한 민원의 가장 작은 id보다 작으면 범위보다 오래된 민원이고, 아니면 분석 뒤에 등록된 민원이다.
     */
    private static SimilarComplaints.NotAnalyzedReason notAnalyzedReason(ClusterResult result, long complaintId) {
        OptionalLong oldest = result.assignments().stream().mapToLong(ClusterResult.Assignment::complaintId).min();
        return oldest.isPresent() && complaintId < oldest.getAsLong()
                ? SimilarComplaints.NotAnalyzedReason.OUT_OF_RANGE
                : SimilarComplaints.NotAnalyzedReason.REGISTERED_AFTER;
    }

    private AnalysisJobView toView(AnalysisJob job) {
        String result = job.getStatus() == AnalysisJobStatus.DONE ? job.getResult() : null;
        String message = job.getStatus() == AnalysisJobStatus.FAILED && job.getResult() != null
                ? jsonMapper.readValue(job.getResult(), JobFailure.class).message()
                : null;
        return new AnalysisJobView(job.getId(), job.getType(), job.getStatus(), job.getParams(), result, message,
                job.getCreatedAt(), job.getFinishedAt());
    }

    private String failure(String message) {
        return jsonMapper.writeValueAsString(new JobFailure(message));
    }
}
