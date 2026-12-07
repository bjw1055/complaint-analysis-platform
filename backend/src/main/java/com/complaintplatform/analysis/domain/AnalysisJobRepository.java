package com.complaintplatform.analysis.domain;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * analysis 모듈 내부 전용. 다른 모듈은 이 저장소를 직접 쓰지 않는다.
 */
public interface AnalysisJobRepository extends JpaRepository<AnalysisJob, Long> {

    /** 이 종류에서 가장 최근의, 해당 상태인 작업 (예: 가장 최근에 끝난 토픽 분석) */
    Optional<AnalysisJob> findFirstByTypeAndStatusOrderByIdDesc(AnalysisType type, AnalysisJobStatus status);

    /** 이 종류에서 가장 최근의, 상태가 statuses 중 하나인 작업 (예: 진행 중인 군집 분석) */
    Optional<AnalysisJob> findFirstByTypeAndStatusInOrderByIdDesc(AnalysisType type, Collection<AnalysisJobStatus> statuses);

    List<AnalysisJob> findByStatusIn(Collection<AnalysisJobStatus> statuses);

    /**
     * 상태를 바꾸려고 읽는다 (SELECT ... FOR UPDATE). 트랜잭션이 끝날 때까지 이 행을 쓰기 잠금으로 잡으므로,
     * 같은 작업을 동시에 바꾸려는 쪽은 앞의 트랜잭션이 커밋한 뒤의 상태를 읽는다. 트랜잭션 안에서만 부른다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AnalysisJob> findWithLockById(Long id);
}
