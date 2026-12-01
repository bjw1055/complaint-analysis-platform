package com.complaintplatform.common.security;

/**
 * 발급한 액세스 토큰과 유효 기간(초).
 */
public record IssuedToken(String value, long expiresInSeconds) {
}
