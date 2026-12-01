package com.complaintplatform.common.security;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Duration;
import java.time.Instant;

/**
 * 로그인에 성공한 사용자에게 액세스 토큰을 발급한다.
 * 클레임: sub = user_id, role = USER/ADMIN, iat, exp
 */
public class JwtTokenIssuer {

    /** SecurityConfig가 이 클레임을 ROLE_USER/ROLE_ADMIN 권한으로 바꾼다. */
    static final String ROLE_CLAIM = "role";

    private final JwtEncoder jwtEncoder;
    private final Duration validity;

    public JwtTokenIssuer(JwtEncoder jwtEncoder, Duration validity) {
        this.jwtEncoder = jwtEncoder;
        this.validity = validity;
    }

    public IssuedToken issue(Long userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(userId))
                .claim(ROLE_CLAIM, role)
                .issuedAt(now)
                .expiresAt(now.plus(validity))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, validity.toSeconds());
    }
}
