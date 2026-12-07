package com.complaintplatform.analysis.application;

/**
 * 분석 실패. 메시지는 작업의 실패 이유로 저장되어 화면에 그대로 보이므로, 민원 내용이나 응답 본문을 넣지 않는다.
 */
public class AnalysisFailedException extends RuntimeException {

    public AnalysisFailedException(String message) {
        super(message);
    }
}
