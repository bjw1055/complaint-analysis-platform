package com.complaintplatform.user;

/**
 * user 모듈이 다른 모듈에 공개하는 인터페이스.
 * MSA 전환(user-service 분리) 때는 이 인터페이스의 구현만 REST 클라이언트로 바꾼다.
 */
public interface UserService {

    /**
     * @throws com.complaintplatform.common.error.BusinessException 사용자가 없으면 USER_NOT_FOUND
     */
    UserInfo getUser(Long userId);
}
