package com.complaintplatform.user;

import java.time.LocalDateTime;

/**
 * 다른 모듈에 넘기는 사용자 정보. User 엔티티 대신 이것을 쓴다.
 */
public record UserInfo(Long id, String email, String name, String role, LocalDateTime createdAt) {
}
