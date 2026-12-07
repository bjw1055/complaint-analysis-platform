/**
 * analysis 모듈: 대시보드 통계, 토픽(LDA)·군집(KMeans) 분석 작업, 유사 민원.
 *
 * <p>대시보드 통계(GET /api/dashboard/stats)는 6단계 화면을 위해 앞당겨 구현했다.
 * 토픽·군집 분석은 7단계에서 구현했다. 분석 요청(POST /api/analysis)은 작업을 PENDING으로 저장하고 바로 돌려주며,
 * 계산은 application.AnalysisRunner가 별도 스레드(@Async)에서 model-service(/topics, /clusters)를 호출해서 한다.
 * 작업 상태(PENDING → RUNNING → DONE 또는 FAILED)는 application.AnalysisJobTransitions가 그 행을 잠그고 바꾼다.
 * 유사 민원은 가장 최근 군집 분석 결과(같은 군집에서 비슷한 민원)로 찾는다.
 *
 * <p>소유 테이블: analysis_jobs. 요청자는 user_id 값만 저장한다.
 * 민원 데이터는 complaint 모듈이 공개한 {@link com.complaintplatform.complaint.ComplaintService}로만 가져온다.
 * 모델과 텍스트 전처리(명사 추출 등)는 model-service에만 있다.
 */
package com.complaintplatform.analysis;
