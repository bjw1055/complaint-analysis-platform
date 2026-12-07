/**
 * complaint 모듈: 민원 등록·목록·상세와 분류 결과 저장.
 *
 * <p>다른 모듈에 공개하는 것은 이 패키지의 {@link com.complaintplatform.complaint.ComplaintService}와
 * 그 인터페이스가 주고받는 레코드({@link com.complaintplatform.complaint.ComplaintStats},
 * {@link com.complaintplatform.complaint.ComplaintText}, {@link com.complaintplatform.complaint.ComplaintBrief})뿐이다.
 * 6단계 대시보드 통계와 7단계 토픽·군집 분석(민원 글, 유사 민원 목록)을 위해 만들었다.
 * 하위 패키지(api, application, domain, infrastructure)는 complaint 모듈 내부 전용이며,
 * 다른 모듈은 Complaint 엔티티와 ComplaintRepository를 직접 쓰지 않는다.
 *
 * <p>소유 테이블: complaints. 작성자는 user_id 값만 저장하고(FK·JOIN 없음),
 * 사용자 정보가 필요하면 {@link com.complaintplatform.user.UserService}로만 조회한다.
 *
 * <p>분류는 infrastructure.ModelServiceClassifier가 model-service(/predict)를 호출한다.
 * 호출이 실패해도 민원 등록은 성공한다 (RECEIVED → CLASSIFIED 또는 FAILED).
 * 전화번호·주민등록번호는 저장 전에 domain.PersonalInfoMasker가 가린다.
 */
package com.complaintplatform.complaint;
