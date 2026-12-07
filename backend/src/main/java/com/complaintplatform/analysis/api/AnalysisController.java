package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.application.AnalysisJobCreated;
import com.complaintplatform.analysis.application.AnalysisJobService;
import com.complaintplatform.analysis.application.AnalysisJobView;
import com.complaintplatform.analysis.application.SimilarComplaints;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.complaintplatform.common.security.CurrentUserId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 토픽·군집 분석 요청과 결과 조회, 유사 민원.
 */
@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private final AnalysisJobService analysisJobService;

    public AnalysisController(AnalysisJobService analysisJobService) {
        this.analysisJobService = analysisJobService;
    }

    /** 분석 요청. 작업을 PENDING으로 저장하고 바로 202와 jobId를 돌려준다. 계산은 뒤에서 따로 돈다. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AnalysisJobCreated request(@CurrentUserId Long userId, @Valid @RequestBody AnalysisRequest request) {
        AnalysisRequest.Params params = request.params() != null ? request.params() : new AnalysisRequest.Params(null, null);
        return analysisJobService.request(userId, request.type(), params.nTopics(), params.k());
    }

    /** 가장 최근에 끝난(DONE) 분석. 대시보드의 주요 토픽에 쓴다. 없으면 404 ANALYSIS_NOT_FOUND */
    @GetMapping("/latest")
    public AnalysisJobView latest(@RequestParam AnalysisType type) {
        return analysisJobService.latest(type);
    }

    /** 가장 최근 군집 분석에서 찾은 유사 민원 (민원 상세의 "유사 민원 N건"). */
    @GetMapping("/similar/{complaintId}")
    public SimilarComplaints similar(@PathVariable Long complaintId) {
        return analysisJobService.similar(complaintId);
    }

    /** 분석 상태·결과. 화면은 상태가 DONE 또는 FAILED가 될 때까지 이것을 다시 부른다. */
    @GetMapping("/{jobId}")
    public AnalysisJobView get(@PathVariable Long jobId) {
        return analysisJobService.get(jobId);
    }
}
