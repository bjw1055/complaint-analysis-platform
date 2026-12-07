/**
 * analysis 모듈: 대시보드 통계, 토픽(LDA)·군집(KMeans) 분석 작업.
 *
 * <p>대시보드 통계(GET /api/dashboard/stats)는 6단계 화면을 위해 앞당겨 구현했다.
 * 토픽·군집 분석은 DEV_GUIDE 7단계에서 구현한다.
 *
 * <p>소유 테이블: analysis_jobs. 요청자는 user_id 값만 저장한다.
 * 민원 데이터는 complaint 모듈이 공개한 {@link com.complaintplatform.complaint.ComplaintService}로만 가져온다.
 */
package com.complaintplatform.analysis;
