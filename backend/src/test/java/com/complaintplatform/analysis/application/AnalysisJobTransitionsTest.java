package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.analysis.domain.AnalysisJobRepository;
import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

/**
 * 상태 변경은 잠근 행을 다시 읽어, 지금 상태에서 할 수 있을 때만 한다. 할 수 없으면 예외 없이 "바꾸지 않음"을 돌려준다.
 * 잠금은 DB가 하므로 DB 없이는 잠금을 걸고 읽는지와 트랜잭션을 거는지만 본다.
 */
@ExtendWith(MockitoExtension.class)
class AnalysisJobTransitionsTest {

    private static final String REASON = "{\"message\": \"시간 안에 끝나지 않아 중단했습니다. 다시 요청해 주세요.\"}";

    @Mock
    AnalysisJobRepository jobRepository;

    private AnalysisJobTransitions transitions;

    @BeforeEach
    void setUp() {
        transitions = new AnalysisJobTransitions(jobRepository);
    }

    /** 잠금을 걸고 읽으면 지금 이 상태인 작업 */
    private AnalysisJob lockedJob(long id, AnalysisJobStatus status) {
        AnalysisJob job = AnalysisJob.request(AnalysisType.TOPIC, "{\"nTopics\": 7}", 2001L);
        ReflectionTestUtils.setField(job, "id", id);
        switch (status) {
            case RUNNING -> job.start();
            case DONE -> {
                job.start();
                job.finish("{\"topics\": []}");
            }
            case FAILED -> job.fail(REASON);
            case PENDING -> {
            }
        }
        given(jobRepository.findWithLockById(id)).willReturn(Optional.of(job));
        return job;
    }

    @Test
    void PENDING_작업을_시작하고_그_작업을_돌려준다() {
        AnalysisJob job = lockedJob(7L, AnalysisJobStatus.PENDING);

        Optional<AnalysisJob> started = transitions.start(7L);

        assertThat(started).containsSame(job);
        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.RUNNING);
        // 엔티티를 통째로 덮어쓰는 save(merge) 대신, 잠근 엔티티의 변경을 커밋할 때 반영한다
        then(jobRepository).should(never()).save(any());
    }

    @Test
    void 그사이_끝난_작업은_시작하지_않는다() {
        AnalysisJob job = lockedJob(7L, AnalysisJobStatus.FAILED);

        assertThat(transitions.start(7L)).isEmpty();
        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
    }

    @Test
    void RUNNING_작업만_완료하고_그사이_FAILED가_된_작업은_덮어쓰지_않는다() {
        AnalysisJob running = lockedJob(7L, AnalysisJobStatus.RUNNING);
        AnalysisJob failed = lockedJob(8L, AnalysisJobStatus.FAILED);

        assertThat(transitions.finish(7L, "{\"topics\": [1]}")).isTrue();
        assertThat(transitions.finish(8L, "{\"topics\": [1]}")).isFalse();

        assertThat(running.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(running.getResult()).isEqualTo("{\"topics\": [1]}");
        assertThat(failed.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failed.getResult()).isEqualTo(REASON);
    }

    @Test
    void 진행_중인_작업만_실패로_바꾸고_끝난_작업은_그대로_둔다() {
        AnalysisJob pending = lockedJob(7L, AnalysisJobStatus.PENDING);
        AnalysisJob running = lockedJob(8L, AnalysisJobStatus.RUNNING);
        AnalysisJob done = lockedJob(9L, AnalysisJobStatus.DONE);

        assertThat(transitions.fail(7L, REASON)).isTrue();
        assertThat(transitions.fail(8L, REASON)).isTrue();
        assertThat(transitions.fail(9L, REASON)).isFalse();

        assertThat(pending.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(running.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(running.getResult()).isEqualTo(REASON);
        assertThat(done.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(done.getResult()).isEqualTo("{\"topics\": []}");
    }

    @Test
    void 없는_작업은_바꾸지_않는다() {
        given(jobRepository.findWithLockById(404L)).willReturn(Optional.empty());

        assertThat(transitions.start(404L)).isEmpty();
        assertThat(transitions.finish(404L, "{}")).isFalse();
        assertThat(transitions.fail(404L, REASON)).isFalse();
    }

    @Test
    void 행을_쓰기_잠금으로_읽고_변경마다_트랜잭션을_건다() throws NoSuchMethodException {
        Lock lock = AnalysisJobRepository.class.getMethod("findWithLockById", Long.class).getAnnotation(Lock.class);

        assertThat(lock).isNotNull();
        assertThat(lock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        for (Method method : new Method[] {
                AnalysisJobTransitions.class.getMethod("start", Long.class),
                AnalysisJobTransitions.class.getMethod("finish", Long.class, String.class),
                AnalysisJobTransitions.class.getMethod("fail", Long.class, String.class)}) {
            assertThat(method.isAnnotationPresent(Transactional.class)).as(method.getName()).isTrue();
        }
    }
}
