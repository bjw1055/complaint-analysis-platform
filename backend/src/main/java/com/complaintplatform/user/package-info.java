/**
 * user 모듈: 회원가입, 로그인(JWT 발급), 내 정보 조회.
 *
 * <p>다른 모듈에 공개하는 것은 이 패키지의 {@link com.complaintplatform.user.UserService}와
 * {@link com.complaintplatform.user.UserInfo}뿐이다. 하위 패키지(api, application, domain)는
 * user 모듈 내부 전용이며, 다른 모듈은 User 엔티티와 UserRepository를 직접 쓰지 않는다.
 *
 * <p>소유 테이블: users
 */
package com.complaintplatform.user;
