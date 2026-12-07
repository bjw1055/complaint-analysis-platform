package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;

/**
 * 분석 작업을 계산한다. 요청을 받은 스레드가 아니라 별도 스레드(@Async)에서 돈다.
 * {@link AnalysisJobService}와 다른 빈이어야 @Async가 걸린다 (같은 빈 안의 호출은 프록시를 거치지 않는다).
 *
 * <p>트랜잭션을 걸지 않는다. model-service를 기다리는 동안(최대 30초) DB 연결을 잡고 있지 않도록
 * 상태 변경(시작, 완료·실패)마다 {@link AnalysisJobTransitions}가 짧은 트랜잭션으로 따로 커밋한다.
 * 계산하는 사이 다른 곳에서 작업을 끝냈으면(예: 오래 멈춘 작업으로 보고 FAILED로 바꿈) 그 상태를 덮어쓰지 않고 결과를 버린다.
 */
@Component
public class AnalysisRunner {

    private static final Logger log = LoggerFactory.getLogger(AnalysisRunner.class);

    private final AnalysisJobTransitions transitions;
    private final ComplaintService complaintService;
    private final ComplaintAnalyzer analyzer;
    private final JsonMapper jsonMapper;
    private final int maxComplaints;

    public AnalysisRunner(AnalysisJobTransitions transitions, ComplaintService complaintService,
                          ComplaintAnalyzer analyzer, JsonMapper jsonMapper, AnalysisProperties properties) {
        this.transitions = transitions;
        this.complaintService = complaintService;
        this.analyzer = analyzer;
        this.jsonMapper = jsonMapper;
        this.maxComplaints = properties.maxComplaints();
    }

    /** PENDING → RUNNING → DONE 또는 FAILED. 계산이 어떤 이유로 실패하든 예외를 밖으로 던지지 않고 FAILED로 저장한다. */
    @Async
    public void run(Long jobId) {
        Optional<AnalysisJob> started = transitions.start(jobId);
        if (started.isEmpty()) {
            // 그사이 다른 곳에서 끝냈다 (예: 오래 멈춘 작업으로 보고 FAILED로 바꿈)
            log.warn("분석 작업 {}이 없거나 이미 끝나서 계산하지 않는다.", jobId);
            return;
        }
        try {
            String result = analyze(started.get());
            if (!transitions.finish(jobId, result)) {
                log.warn("분석 작업 {}이 계산하는 사이 다른 곳에서 끝나 결과를 버린다.", jobId);
            }
        } catch (AnalysisFailedException e) {
            log.warn("분석 작업 {} 실패: {}", jobId, e.getMessage());
            fail(jobId, e.getMessage());
        } catch (RuntimeException e) {
            // 예외 메시지에는 민원 내용이 섞일 수 있어 종류만 남긴다 (ModelServiceClassifier와 같다).
            log.error("분석 작업 {} 실패: {}", jobId, e.getClass().getName());
            fail(jobId, "분석 중 오류가 발생했습니다.");
        }
    }

    /** 최근 민원을 가져와 model-service로 계산하고, 결과 JSON을 돌려준다. */
    private String analyze(AnalysisJob job) {
        AnalysisParams params = jsonMapper.readValue(job.getParams(), AnalysisParams.class);
        List<ComplaintText> complaints = complaintService.getRecentTexts(maxComplaints);
        if (complaints.isEmpty()) {
            throw new AnalysisFailedException("분석할 민원이 없습니다.");
        }
        Object result = switch (job.getType()) {
            case TOPIC -> analyzer.topics(complaints, params.nTopics());
            case CLUSTER -> analyzer.clusters(complaints, params.k());
        };
        return jsonMapper.writeValueAsString(result);
    }

    private void fail(Long jobId, String message) {
        if (!transitions.fail(jobId, jsonMapper.writeValueAsString(new JobFailure(message)))) {
            log.warn("분석 작업 {}이 계산하는 사이 다른 곳에서 끝나 실패 이유를 버린다.", jobId);
        }
    }
}
