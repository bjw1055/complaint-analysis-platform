package com.complaintplatform.analysis.application;

/**
 * FAILED 작업의 analysis_jobs.result에 저장하는 실패 이유 ({"message": "..."}).
 * 화면에 그대로 보이므로 민원 내용이나 외부 응답 본문을 넣지 않는다.
 */
public record JobFailure(String message) {
}
