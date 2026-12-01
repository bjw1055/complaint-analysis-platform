package com.complaintplatform.user.api;

import com.complaintplatform.common.security.IssuedToken;

/**
 * 로그인 응답. 이후 요청에 Authorization: Bearer {accessToken} 헤더를 붙인다.
 *
 * @param expiresIn 토큰 유효 기간(초)
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    public static TokenResponse bearer(IssuedToken token) {
        return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
    }
}
