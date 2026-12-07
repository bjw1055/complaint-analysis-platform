package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJob;
import com.complaintplatform.analysis.domain.AnalysisJobRepository;
import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintText;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

/**
 * 상태 변경은 진짜 AnalysisJobTransitions로 한다. 저장소(mock)는 잠금을 걸고 읽을 때마다 같은 작업 객체를 돌려주므로,
 * 다른 스레드가 그 객체의 상태를 바꾸면 DB에 커밋된 변경을 다시 읽은 것과 같다.
 */
@ExtendWith(MockitoExtension.class)
class AnalysisRunnerTest {

    private static final int MAX_COMPLAINTS = 100;
    private static final List<ComplaintText> TEXTS = List.of(
            new ComplaintText(11L, "여권 발급 기간", "여권을 새로 만들면 며칠 걸리나요"),
            new ComplaintText(12L, "기초연금 신청", "부모님 기초연금을 대신 신청할 수 있나요"));
    private static final String STALE_MESSAGE = "시간 안에 끝나지 않아 중단했습니다. 다시 요청해 주세요.";

    @Mock
    AnalysisJobRepository jobRepository;

    @Mock
    ComplaintService complaintService;

    @Mock
    ComplaintAnalyzer analyzer;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private AnalysisRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AnalysisRunner(new AnalysisJobTransitions(jobRepository), complaintService, analyzer, jsonMapper,
                new AnalysisProperties(MAX_COMPLAINTS, null, null));
    }

    private AnalysisJob pendingJob(long id, AnalysisType type, String params) {
        AnalysisJob job = AnalysisJob.request(type, params, 2001L);
        ReflectionTestUtils.setField(job, "id", id);
        given(jobRepository.findWithLockById(id)).willReturn(Optional.of(job));
        return job;
    }

    private String failureMessage(AnalysisJob job) {
        return jsonMapper.readValue(job.getResult(), JobFailure.class).message();
    }

    /** 다른 곳(요청 스레드)이 오래 멈춘 작업으로 보고 FAILED로 바꾼다. */
    private void markStale(AnalysisJob job) {
        job.fail(jsonMapper.writeValueAsString(new JobFailure(STALE_MESSAGE)));
    }

    @Test
    void 토픽을_계산해_결과와_함께_DONE으로_저장한다() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(TEXTS);
        TopicResult result = new TopicResult(2, 2, List.of(new TopicResult.Topic(0, List.of("여권", "발급"), 1)));
        List<AnalysisJobStatus> statusWhileAnalyzing = new ArrayList<>();
        given(analyzer.topics(TEXTS, 7)).willAnswer(invocation -> {
            statusWhileAnalyzing.add(job.getStatus());
            return result;
        });

        runner.run(7L);

        assertThat(statusWhileAnalyzing).containsExactly(AnalysisJobStatus.RUNNING);
        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(jsonMapper.readValue(job.getResult(), TopicResult.class)).isEqualTo(result);
        assertThat(job.getFinishedAt()).isNotNull();
        // 엔티티를 통째로 덮어쓰는 save(merge)는 쓰지 않는다
        then(jobRepository).should(never()).save(any());
    }

    @Test
    void 군집_수가_없으면_자동으로_고르게_null을_넘긴다() {
        AnalysisJob job = pendingJob(8L, AnalysisType.CLUSTER, "{}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(TEXTS);
        ClusterResult result = new ClusterResult(2, 2, 2, 0.5,
                List.of(new ClusterResult.Cluster(0, List.of("여권"), 1), new ClusterResult.Cluster(1, List.of("기초연금"), 1)),
                List.of(new ClusterResult.Assignment(11L, 0, List.of()), new ClusterResult.Assignment(12L, 1, List.of())));
        given(analyzer.clusters(TEXTS, null)).willReturn(result);

        runner.run(8L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.DONE);
        assertThat(jsonMapper.readValue(job.getResult(), ClusterResult.class)).isEqualTo(result);
    }

    @Test
    void 계산하지_못하면_그_이유와_함께_FAILED로_저장한다() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(TEXTS);
        given(analyzer.topics(TEXTS, 7))
                .willThrow(new AnalysisFailedException("다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다."));

        runner.run(7L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(job)).isEqualTo("다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다.");
        assertThat(job.getFinishedAt()).isNotNull();
    }

    @Test
    void 민원이_없으면_계산하지_않고_FAILED() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(List.of());

        runner.run(7L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(job)).isEqualTo("분석할 민원이 없습니다.");
        then(analyzer).shouldHaveNoInteractions();
    }

    @Test
    void 예상하지_못한_오류도_FAILED로_저장하고_메시지는_내보내지_않는다() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS))
                .willThrow(new IllegalStateException("민원 내용이 섞인 메시지 010-1234-5678"));

        runner.run(7L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(job)).isEqualTo("분석 중 오류가 발생했습니다.");
    }

    @Test
    void 계산하는_사이_다른_곳에서_FAILED로_바꾼_작업은_결과로_덮어쓰지_않는다() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(TEXTS);
        given(analyzer.topics(TEXTS, 7)).willAnswer(invocation -> {
            markStale(job);
            return new TopicResult(2, 2, List.of());
        });

        runner.run(7L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(job)).isEqualTo(STALE_MESSAGE);
    }

    @Test
    void 계산이_실패해도_그사이_끝난_작업의_실패_이유는_덮어쓰지_않는다() {
        AnalysisJob job = pendingJob(7L, AnalysisType.TOPIC, "{\"nTopics\": 7}");
        given(complaintService.getRecentTexts(MAX_COMPLAINTS)).willReturn(TEXTS);
        given(analyzer.topics(TEXTS, 7)).willAnswer(invocation -> {
            markStale(job);
            throw new AnalysisFailedException("분석 서버(model-service)가 제한 시간 안에 응답하지 않았습니다.");
        });

        runner.run(7L);

        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.FAILED);
        assertThat(failureMessage(job)).isEqualTo(STALE_MESSAGE);
    }

    @Test
    void PENDING이_아닌_작업은_건너뛴다() {
        AnalysisJob job = AnalysisJob.request(AnalysisType.TOPIC, "{}", 2001L);
        ReflectionTestUtils.setField(job, "id", 7L);
        markStale(job);
        given(jobRepository.findWithLockById(7L)).willReturn(Optional.of(job));

        runner.run(7L);

        assertThat(failureMessage(job)).isEqualTo(STALE_MESSAGE);
        then(complaintService).shouldHaveNoInteractions();
        then(analyzer).shouldHaveNoInteractions();
    }

    @Test
    void 없는_작업은_건너뛴다() {
        given(jobRepository.findWithLockById(7L)).willReturn(Optional.empty());

        runner.run(7L);

        then(complaintService).shouldHaveNoInteractions();
        then(analyzer).shouldHaveNoInteractions();
    }
}
