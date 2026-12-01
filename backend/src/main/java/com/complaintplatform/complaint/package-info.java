/**
 * complaint 모듈: 민원 등록·목록·상세와 분류 결과 저장 (DEV_GUIDE 4단계에서 구현).
 *
 * <p>소유 테이블: complaints. 작성자는 user_id 값만 저장하고(FK·JOIN 없음),
 * 사용자 정보가 필요하면 {@link com.complaintplatform.user.UserService}로만 조회한다.
 * 분류는 model-service(/predict)를 호출하며, 호출이 실패해도 민원 등록은 성공해야 한다.
 */
package com.complaintplatform.complaint;
