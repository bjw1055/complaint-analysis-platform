package com.complaintplatform.analysis.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 작업 상태는 PENDING → RUNNING → DONE 또는 FAILED로만 바뀐다.
 */
class AnalysisJobTest {

    private static AnalysisJob pending() {
        return AnalysisJob.request(AnalysisType.TOPIC, "{\"nTopics\": 7}", 2001L);
    }

    @Test
    void 요청하면_PENDING이다() {
        AnalysisJob job = pending();

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.PENDING);
        assertThat(job.getResult()).isNull();
        assertThat(job.getFinishedAt()).isNull();
    }

    @Test
    void 시작하고_끝내면_결과와_끝난_시각이_남는다() {
        AnalysisJob job = pending();

        job.start();
        job.finish("{\"topics\": []}");

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(job.getResult()).isEqualTo("{\"topics\": []}");
        assertThat(job.getFinishedAt()).isNotNull();
    }

    @Test
    void 시작하지_않은_작업은_끝낼_수_없다() {
        assertThatThrownBy(() -> pending().finish("{}")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 이미_시작한_작업은_다시_시작할_수_없다() {
        AnalysisJob job = pending();
        job.start();

        assertThatThrownBy(job::start).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 진행_중인_작업만_실패로_바꿀_수_있다() {
        AnalysisJob pending = pending();
        pending.fail("{\"message\": \"이유\"}");
        AnalysisJob running = pending();
        running.start();
        running.fail("{\"message\": \"이유\"}");
        AnalysisJob done = pending();
        done.start();
        done.finish("{}");

        assertThat(pending.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(running.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(running.getFinishedAt()).isNotNull();
        assertThatThrownBy(() -> done.fail("{}")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 지금_상태에서_할_수_있는_변경을_알려준다() {
        AnalysisJob pending = pending();
        AnalysisJob running = pending();
        running.start();
        AnalysisJob failed = pending();
        failed.fail("{\"message\": \"이유\"}");

        assertThat(pending.canStart()).isTrue();
        assertThat(pending.canFinish()).isFalse();
        assertThat(pending.canFail()).isTrue();
        assertThat(running.canStart()).isFalse();
        assertThat(running.canFinish()).isTrue();
        assertThat(running.canFail()).isTrue();
        assertThat(failed.canStart()).isFalse();
        assertThat(failed.canFinish()).isFalse();
        assertThat(failed.canFail()).isFalse();
    }
}
