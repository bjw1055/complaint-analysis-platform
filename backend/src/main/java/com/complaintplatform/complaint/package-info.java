/**
 * complaint 모듈: 민원 등록·목록·상세와 분류 결과 저장.
 *
 * <p>하위 패키지(api, application, domain, infrastructure)는 complaint 모듈 내부 전용이다.
 * 다른 모듈에 공개하는 것은 이 패키지의 {@link com.complaintplatform.complaint.ComplaintStatisticsService}
 * (대시보드 통계)뿐이다. 7단계 분석용 민원 텍스트 조회 Service도 이 패키지에 만든다.
 *
 * <p>소유 테이블: complaints. 작성자는 user_id 값만 저장하고(FK·JOIN 없음),
 * 사용자 정보가 필요하면 {@link com.complaintplatform.user.UserService}로만 조회한다.
 *
 * <p>분류는 infrastructure.ModelServiceClassifier가 model-service(/predict)를 호출한다.
 * 호출이 실패해도 민원 등록은 성공한다 (RECEIVED → CLASSIFIED 또는 FAILED).
 * 전화번호·주민등록번호는 저장 전에 domain.PersonalInfoMasker가 가린다.
 */
package com.complaintplatform.complaint;
