package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.analysis.domain.AnalysisJobRepository;
import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.complaint.ComplaintBrief;
import com.complaintplatform.complaint.ComplaintService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;

/**
 * 상태 변경은 진짜 AnalysisJobTransitions로 한다. 저장소(mock)의 findWithLockById가 돌려주는 객체가 DB의 지금 상태다.
 */
@ExtendWith(MockitoExtension.class)
class AnalysisJobServiceTest {

    private static final long USER_ID = 2001L;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 15, 0, 0);
    private static final Clock CLOCK = Clock.fixed(NOW.atZone(SEOUL).toInstant(), SEOUL);
    private static final String RESTARTED = "서버가 다시 시작되어 분석이 중단되었습니다. 다시 요청해 주세요.";

    @Mock
    AnalysisJobRepository jobRepository;

    @Mock
    AnalysisRunner runner;

    @Mock
    ComplaintService complaintService;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private AnalysisJobService service;
    /** save()로 저장한 새 작업 (마지막 것) */
    private AnalysisJob savedJob;

    @BeforeEach
    void setUp() {
        service = new AnalysisJobService(jobRepository, new AnalysisJobTransitions(jobRepository), runner,
                complaintService, jsonMapper, CLOCK);
    }

    /** 상태와 만든 시각을 정한 작업. DONE·FAILED면 result를 결과·실패 이유로 넣는다. */
    private static AnalysisJob job(long id, AnalysisType type, AnalysisJobStatus status, LocalDateTime createdAt,
                                   String result) {
        AnalysisJob job = AnalysisJob.request(type, "{}", USER_ID);
        ReflectionTestUtils.setField(job, "id", id);
        ReflectionTestUtils.setField(job, "createdAt", createdAt);
        switch (status) {
            case RUNNING -> job.start();
            case DONE -> {
                job.start();
                job.finish(result);
            }
            case FAILED -> job.fail(result);
            case PENDING -> {
            }
        }
        return job;
    }

    /** 새 작업을 저장하면 id를 매긴다 (DB의 AUTO_INCREMENT 대신). */
    private void saveAssignsId(long id) {
        given(jobRepository.save(any(AnalysisJob.class))).willAnswer(invocation -> {
            AnalysisJob job = invocation.getArgument(0);
            if (job.getId() == null) {
                ReflectionTestUtils.setField(job, "id", id);
            }
            savedJob = job;
            return job;
        });
    }

    /** 잠금을 걸고 읽으면 이 작업이 나온다. */
    private void lockedReadReturns(AnalysisJob job) {
        given(jobRepository.findWithLockById(job.getId())).willReturn(Optional.of(job));
    }

    private void noJobInProgress(AnalysisType type) {
        given(jobRepository.findFirstByTypeAndStatusInOrderByIdDesc(type, AnalysisJobStatus.IN_PROGRESS))
                .willReturn(Optional.empty());
    }

    private String failureMessage(AnalysisJob job) {
        return jsonMapper.readValue(job.getResult(), JobFailure.class).message();
    }

    private static ComplaintBrief brief(long id, String title) {
        return new ComplaintBrief(id, title, "복지", "CLASSIFIED", NOW);
    }

    @Test
    void 토픽_분석을_요청하면_PENDING으로_저장하고_계산을_시작한다() {
        noJobInProgress(AnalysisType.TOPIC);
        saveAssignsId(7L);

        AnalysisJobCreated created = service.request(USER_ID, AnalysisType.TOPIC, null, null);

        assertThat(created).isEqualTo(new AnalysisJobCreated(7L, AnalysisJobStatus.PENDING));
        ArgumentCaptor<AnalysisJob> saved = ArgumentCaptor.forClass(AnalysisJob.class);
        then(jobRepository).should().save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(AnalysisType.TOPIC);
        assertThat(saved.getValue().getStatus()).isEqualTo(AnalysisJobStatus.PENDING);
        assertThat(saved.getValue().getRequestedBy()).isEqualTo(USER_ID);
        // 토픽 수를 주지 않으면 기본값(7)을 저장한다
        assertThat(saved.getValue().getParams()).isEqualTo("{\"nTopics\":7}");
        then(runner).should().run(7L);
    }

    @Test
    void 군집_분석은_k만_저장하고_없으면_빈_조건이다() {
        noJobInProgress(AnalysisType.CLUSTER);
        saveAssignsId(8L);

        service.request(USER_ID, AnalysisType.CLUSTER, 5, null);

        ArgumentCaptor<AnalysisJob> saved = ArgumentCaptor.forClass(AnalysisJob.class);
        then(jobRepository).should().save(saved.capture());
        assertThat(saved.getValue().getParams()).isEqualTo("{}");
    }

    @Test
    void 같은_종류의_분석이_진행_중이면_새로_만들지_않고_그_작업을_돌려준다() {
        AnalysisJob running = job(5L, AnalysisType.TOPIC, AnalysisJobStatus.RUNNING, NOW.minusMinutes(1), null);
        given(jobRepository.findFirstByTypeAndStatusInOrderByIdDesc(AnalysisType.TOPIC, AnalysisJobStatus.IN_PROGRESS))
                .willReturn(Optional.of(running));

        AnalysisJobCreated created = service.request(USER_ID, AnalysisType.TOPIC, 7, null);

        assertThat(created).isEqualTo(new AnalysisJobCreated(5L, AnalysisJobStatus.RUNNING));
        then(jobRepository).should(never()).save(any());
        then(runner).shouldHaveNoInteractions();
    }

    @Test
    void 오래_멈춘_작업은_FAILED로_바꾸고_새로_시작한다() {
        // 만든 지 3분: 정상이면 30초(model-service 제한 시간)에 DB 시간을 조금 더한 만큼 안에 끝난다
        AnalysisJob stale = job(5L, AnalysisType.TOPIC, AnalysisJobStatus.RUNNING, NOW.minusMinutes(3), null);
        given(jobRepository.findFirstByTypeAndStatusInOrderByIdDesc(AnalysisType.TOPIC, AnalysisJobStatus.IN_PROGRESS))
                .willReturn(Optional.of(stale));
        lockedReadReturns(stale);
        saveAssignsId(6L);

        AnalysisJobCreated created = service.request(USER_ID, AnalysisType.TOPIC, 7, null);

        assertThat(stale.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(stale)).contains("시간 안에 끝나지 않아");
        assertThat(created).isEqualTo(new AnalysisJobCreated(6L, AnalysisJobStatus.PENDING));
        then(runner).should().run(6L);
    }

    @Test
    void 멈춘_줄_알았던_작업이_그사이_끝났으면_덮어쓰지_않고_새로_시작한다() {
        // 진행 중으로 읽었지만, 잠그고 다시 읽으니 계산 스레드가 그사이 끝냈다
        AnalysisJob seen = job(5L, AnalysisType.TOPIC, AnalysisJobStatus.RUNNING, NOW.minusMinutes(3), null);
        AnalysisJob current = job(5L, AnalysisType.TOPIC, AnalysisJobStatus.DONE, NOW.minusMinutes(3), "{\"topics\": []}");
        given(jobRepository.findFirstByTypeAndStatusInOrderByIdDesc(AnalysisType.TOPIC, AnalysisJobStatus.IN_PROGRESS))
                .willReturn(Optional.of(seen));
        lockedReadReturns(current);
        saveAssignsId(6L);

        AnalysisJobCreated created = service.request(USER_ID, AnalysisType.TOPIC, 7, null);

        assertThat(current.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(current.getResult()).isEqualTo("{\"topics\": []}");
        assertThat(created).isEqualTo(new AnalysisJobCreated(6L, AnalysisJobStatus.PENDING));
        then(runner).should().run(6L);
    }

    @Test
    void 계산을_시작하지_못하면_FAILED로_저장한다() {
        noJobInProgress(AnalysisType.TOPIC);
        saveAssignsId(7L);
        given(jobRepository.findWithLockById(7L)).willAnswer(invocation -> Optional.of(savedJob));
        willThrow(new TaskRejectedException("대기열이 가득 참")).given(runner).run(7L);

        AnalysisJobCreated created = service.request(USER_ID, AnalysisType.TOPIC, 7, null);

        assertThat(created).isEqualTo(new AnalysisJobCreated(7L, AnalysisJobStatus.FAILED));
        assertThat(savedJob.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(savedJob)).isEqualTo("지금은 분석을 시작할 수 없습니다. 잠시 뒤 다시 요청해 주세요.");
    }

    @Test
    void 끝난_작업은_결과를_실패한_작업은_이유를_돌려준다() {
        given(jobRepository.findById(7L)).willReturn(Optional.of(
                job(7L, AnalysisType.TOPIC, AnalysisJobStatus.DONE, NOW, "{\"topics\": []}")));
        given(jobRepository.findById(8L)).willReturn(Optional.of(
                job(8L, AnalysisType.CLUSTER, AnalysisJobStatus.FAILED, NOW, "{\"message\": \"분석할 민원이 없습니다.\"}")));
        given(jobRepository.findById(9L)).willReturn(Optional.of(
                job(9L, AnalysisType.CLUSTER, AnalysisJobStatus.RUNNING, NOW, null)));

        AnalysisJobView done = service.get(7L);
        AnalysisJobView failed = service.get(8L);
        AnalysisJobView running = service.get(9L);

        assertThat(done.result()).isEqualTo("{\"topics\": []}");
        assertThat(done.message()).isNull();
        assertThat(done.finishedAt()).isNotNull();
        assertThat(failed.result()).isNull();
        assertThat(failed.message()).isEqualTo("분석할 민원이 없습니다.");
        assertThat(running.result()).isNull();
        assertThat(running.message()).isNull();
        assertThat(running.finishedAt()).isNull();
    }

    @Test
    void 없는_작업이면_ANALYSIS_NOT_FOUND() {
        given(jobRepository.findById(404L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(404L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    @Test
    void 끝난_분석이_없으면_latest도_ANALYSIS_NOT_FOUND() {
        given(jobRepository.findFirstByTypeAndStatusOrderByIdDesc(AnalysisType.TOPIC, AnalysisJobStatus.DONE))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.latest(AnalysisType.TOPIC))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    /** 민원 46, 47이 분석에 들어 있다. 46의 유사 민원 중 77은 분석 뒤에 지워졌다. 47은 명사가 없었다. */
    private AnalysisJob doneClusterJob() {
        return doneClusterJob(new ClusterResult(3, 2, 2, 0.31,
                List.of(new ClusterResult.Cluster(0, List.of("기초연금", "대리"), 2),
                        new ClusterResult.Cluster(1, List.of("여권"), 1)),
                List.of(new ClusterResult.Assignment(46L, 0, List.of(
                                new ClusterResult.Neighbor(49L, 0.6872),
                                new ClusterResult.Neighbor(77L, 0.3),
                                new ClusterResult.Neighbor(50L, 0.26))),
                        new ClusterResult.Assignment(47L, ClusterResult.NO_CLUSTER, List.of()))));
    }

    private AnalysisJob doneClusterJob(ClusterResult result) {
        AnalysisJob job = job(8L, AnalysisType.CLUSTER, AnalysisJobStatus.DONE, NOW, jsonMapper.writeValueAsString(result));
        given(jobRepository.findFirstByTypeAndStatusOrderByIdDesc(AnalysisType.CLUSTER, AnalysisJobStatus.DONE))
                .willReturn(Optional.of(job));
        return job;
    }

    @Test
    void 같은_군집의_비슷한_민원을_비슷한_순으로_분류_상태와_함께_돌려주고_지워진_민원은_뺀다() {
        given(complaintService.getBriefs(List.of(46L))).willReturn(List.of(brief(46L, "기초연금 대리 신청")));
        AnalysisJob job = doneClusterJob();
        given(complaintService.getBriefs(List.of(49L, 77L, 50L)))
                .willReturn(List.of(brief(49L, "기초연금 지급일"),
                        new ComplaintBrief(50L, "기초연금 감액 이유", null, "FAILED", NOW)));

        SimilarComplaints similar = service.similar(46L);

        assertThat(similar.complaintId()).isEqualTo(46L);
        assertThat(similar.jobId()).isEqualTo(8L);
        assertThat(similar.analyzedAt()).isEqualTo(job.getFinishedAt());
        assertThat(similar.analyzed()).isTrue();
        assertThat(similar.notAnalyzedReason()).isNull();
        assertThat(similar.cluster()).isEqualTo(0);
        assertThat(similar.keywords()).containsExactly("기초연금", "대리");
        assertThat(similar.similar()).containsExactly(
                new SimilarComplaints.Item(49L, "기초연금 지급일", "복지", "CLASSIFIED", 0.6872),
                new SimilarComplaints.Item(50L, "기초연금 감액 이유", null, "FAILED", 0.26));
    }

    @Test
    void 분석_뒤에_등록된_민원은_analyzed가_false이고_이유는_REGISTERED_AFTER() {
        given(complaintService.getBriefs(List.of(99L))).willReturn(List.of(brief(99L, "새 민원")));
        doneClusterJob();

        SimilarComplaints similar = service.similar(99L);

        assertThat(similar.analyzed()).isFalse();
        assertThat(similar.notAnalyzedReason()).isEqualTo(SimilarComplaints.NotAnalyzedReason.REGISTERED_AFTER);
        assertThat(similar.cluster()).isNull();
        assertThat(similar.keywords()).isEmpty();
        assertThat(similar.similar()).isEmpty();
    }

    @Test
    void 분석한_범위보다_오래된_민원은_이유가_OUT_OF_RANGE() {
        // 분석은 최근 민원만 본다. 분석한 민원의 가장 작은 id는 46이다.
        given(complaintService.getBriefs(List.of(12L))).willReturn(List.of(brief(12L, "오래된 민원")));
        doneClusterJob();

        SimilarComplaints similar = service.similar(12L);

        assertThat(similar.analyzed()).isFalse();
        assertThat(similar.notAnalyzedReason()).isEqualTo(SimilarComplaints.NotAnalyzedReason.OUT_OF_RANGE);
        assertThat(similar.cluster()).isNull();
        assertThat(similar.similar()).isEmpty();
    }

    @Test
    void 분석_결과에_민원이_하나도_없으면_이유는_REGISTERED_AFTER() {
        given(complaintService.getBriefs(List.of(12L))).willReturn(List.of(brief(12L, "민원")));
        doneClusterJob(new ClusterResult(0, 0, 2, 0.0, List.of(), List.of()));

        SimilarComplaints similar = service.similar(12L);

        assertThat(similar.analyzed()).isFalse();
        assertThat(similar.notAnalyzedReason()).isEqualTo(SimilarComplaints.NotAnalyzedReason.REGISTERED_AFTER);
    }

    @Test
    void 명사가_없어_군집에_들지_못한_민원은_유사_민원이_없다() {
        given(complaintService.getBriefs(List.of(47L))).willReturn(List.of(brief(47L, "!!!")));
        doneClusterJob();

        SimilarComplaints similar = service.similar(47L);

        assertThat(similar.analyzed()).isTrue();
        assertThat(similar.notAnalyzedReason()).isNull();
        assertThat(similar.cluster()).isNull();
        assertThat(similar.keywords()).isEmpty();
        assertThat(similar.similar()).isEmpty();
    }

    @Test
    void 없는_민원이면_COMPLAINT_NOT_FOUND() {
        given(complaintService.getBriefs(List.of(404L))).willReturn(List.of());

        assertThatThrownBy(() -> service.similar(404L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.COMPLAINT_NOT_FOUND));
        then(jobRepository).shouldHaveNoInteractions();
    }

    @Test
    void 끝난_군집_분석이_없으면_유사_민원도_ANALYSIS_NOT_FOUND() {
        given(complaintService.getBriefs(List.of(46L))).willReturn(List.of(brief(46L, "기초연금 대리 신청")));
        given(jobRepository.findFirstByTypeAndStatusOrderByIdDesc(AnalysisType.CLUSTER, AnalysisJobStatus.DONE))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> service.similar(46L))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ANALYSIS_NOT_FOUND));
    }

    @Test
    void 서버가_시작되면_진행_중인_작업을_만든_시각과_상관없이_모두_FAILED로_바꾼다() {
        AnalysisJob running = job(5L, AnalysisType.TOPIC, AnalysisJobStatus.RUNNING, NOW.minusMinutes(3), null);
        AnalysisJob pending = job(6L, AnalysisType.CLUSTER, AnalysisJobStatus.PENDING, NOW, null);
        // 서버의 시간대가 바뀌면(예: KST → UTC) 지난 실행의 작업이 지금보다 뒤에 만든 것처럼 보인다
        AnalysisJob otherZone = job(7L, AnalysisType.TOPIC, AnalysisJobStatus.PENDING, NOW.plusHours(9), null);
        given(jobRepository.findByStatusIn(AnalysisJobStatus.IN_PROGRESS)).willReturn(List.of(running, pending, otherZone));
        lockedReadReturns(running);
        lockedReadReturns(pending);
        lockedReadReturns(otherZone);

        service.afterSingletonsInstantiated();

        for (AnalysisJob job : List.of(running, pending, otherZone)) {
            assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
            assertThat(failureMessage(job)).isEqualTo(RESTARTED);
            assertThat(job.getFinishedAt()).isNotNull();
        }
    }

    @Test
    void 서버_시작_때_정리하지_못해도_예외를_던지지_않는다() {
        given(jobRepository.findByStatusIn(AnalysisJobStatus.IN_PROGRESS))
                .willThrow(new DataAccessResourceFailureException("DB에 연결하지 못함"));

        assertThatCode(service::afterSingletonsInstantiated).doesNotThrowAnyException();
    }

    @Test
    void 서버_시작_때_한_작업을_바꾸지_못해도_나머지는_FAILED로_바꾼다() {
        AnalysisJob broken = job(8L, AnalysisType.TOPIC, AnalysisJobStatus.RUNNING, NOW, null);
        AnalysisJob next = job(9L, AnalysisType.CLUSTER, AnalysisJobStatus.PENDING, NOW, null);
        given(jobRepository.findByStatusIn(AnalysisJobStatus.IN_PROGRESS)).willReturn(List.of(broken, next));
        given(jobRepository.findWithLockById(8L)).willThrow(new DataAccessResourceFailureException("잠금 대기 시간 초과"));
        lockedReadReturns(next);

        assertThatCode(service::afterSingletonsInstantiated).doesNotThrowAnyException();

        assertThat(broken.getStatus()).isEqualTo(AnalysisJobStatus.RUNNING);
        assertThat(next.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(next)).isEqualTo(RESTARTED);
    }
}
