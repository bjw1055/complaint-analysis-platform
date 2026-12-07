package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.analysis.domain.AnalysisJobRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * 분석 작업의 상태 변경(시작·완료·실패). 상태는 모두 여기서만 바꾼다.
 *
 * <p>상태를 바꾸는 곳이 여럿이다: 계산 스레드의 {@link AnalysisRunner}, 그리고 {@link AnalysisJobService}의
 * 오래 멈춘 작업 정리(요청 스레드)와 서버 시작 때의 정리. 미리 읽어 둔 엔티티를 고쳐서 save(merge)하면
 * 그사이 다른 곳이 바꾼 상태를 덮어쓴다 (예: 멈춘 것으로 보고 FAILED로 바꾼 작업을 계산 스레드가 DONE으로 되돌림).
 * 그래서 메서드마다 트랜잭션을 열고 그 행을 쓰기 잠금으로 다시 읽은 뒤, AnalysisJob의 규칙(start, finish, fail)대로 바꾼다.
 * 늦게 온 쪽은 앞에서 바뀐 상태를 읽는다. 버전 컬럼을 두지 않아도 되므로 스키마는 그대로다.
 *
 * <p>지금 상태에서 할 수 없는 변경이면 예외를 던지지 않고 "바꾸지 않음"을 돌려준다. 부른 쪽이 경고 로그를 남긴다.
 * 트랜잭션은 이 메서드 안에서만 열리므로, 계산 스레드는 model-service를 기다리는 동안 트랜잭션도 DB 연결도 잡지 않는다.
 */
@Component
public class AnalysisJobTransitions {

    private final AnalysisJobRepository jobRepository;

    public AnalysisJobTransitions(AnalysisJobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    /**
     * PENDING → RUNNING.
     *
     * @return 시작한 작업. 없는 작업이거나 PENDING이 아니면(그사이 다른 곳에서 끝냄) 빈 값
     */
    @Transactional
    public Optional<AnalysisJob> start(Long jobId) {
        Optional<AnalysisJob> job = jobRepository.findWithLockById(jobId).filter(AnalysisJob::canStart);
        job.ifPresent(AnalysisJob::start);
        return job;
    }

    /**
     * RUNNING → DONE.
     *
     * @param result 분석 결과 JSON
     * @return 바꿨으면 true. 없는 작업이거나 RUNNING이 아니면(그사이 다른 곳에서 끝냄) false
     */
    @Transactional
    public boolean finish(Long jobId, String result) {
        Optional<AnalysisJob> job = jobRepository.findWithLockById(jobId).filter(AnalysisJob::canFinish);
        job.ifPresent(found -> found.finish(result));
        return job.isPresent();
    }

    /**
     * PENDING 또는 RUNNING → FAILED.
     *
     * @param reason 실패 이유 JSON ({@link JobFailure})
     * @return 바꿨으면 true. 없는 작업이거나 이미 끝났으면 false
     */
    @Transactional
    public boolean fail(Long jobId, String reason) {
        Optional<AnalysisJob> job = jobRepository.findWithLockById(jobId).filter(AnalysisJob::canFail);
        job.ifPresent(found -> found.fail(reason));
        return job.isPresent();
    }
}
