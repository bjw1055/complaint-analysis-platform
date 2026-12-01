package com.complaintplatform.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * application.yml의 jwt.* 설정.
 *
 * @param secret               HS256 서명 키. .env의 JWT_SECRET (32바이트 이상)
 * @param accessTokenValidity  액세스 토큰 유효 기간 (기본 1시간)
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, Duration accessTokenValidity) {

    public JwtProperties {
        if (accessTokenValidity == null) {
            accessTokenValidity = Duration.ofHours(1);
        }
    }
}
