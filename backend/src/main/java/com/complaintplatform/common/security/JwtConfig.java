package com.complaintplatform.common.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * JWT 발급(Encoder)과 검증(Decoder) 설정. HS256 대칭키를 쓰며 키는 .env의 JWT_SECRET에서 온다.
 * 검증은 Spring Security Resource Server가 이 JwtDecoder로 처리한다 (서명, 만료 확인).
 * MSA 전환 시 발급은 user-service, 검증은 게이트웨이가 같은 키로 맡는다.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    /** HS256은 256비트(32바이트) 이상의 키가 필요하다. */
    private static final int MIN_SECRET_BYTES = 32;

    @Bean
JwtEncoder jwtEncoder(JwtProperties properties) {
        return NimbusJwtEncoder.withSecretKey(secretKey(properties))
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Bean
JwtDecoder jwtDecoder(JwtProperties properties) {
        return NimbusJwtDecoder.withSecretKey(secretKey(properties))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    @Bean
JwtTokenIssuer jwtTokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new JwtTokenIssuer(jwtEncoder, properties.accessTokenValidity());
    }

    private static SecretKey secretKey(JwtProperties properties) {
        String secret = properties.secret();
        byte[] bytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET은 " + MIN_SECRET_BYTES + "바이트 이상이어야 합니다 (현재 " + bytes.length + "바이트).");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
