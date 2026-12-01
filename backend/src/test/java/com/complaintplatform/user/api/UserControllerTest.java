package com.complaintplatform.user.api;

import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.common.security.SecurityConfig;
import com.complaintplatform.user.UserInfo;
import com.complaintplatform.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 보안 필터와 JWT 검증을 거쳐 /api/users/me 를 호출한다 (DB는 쓰지 않음).
 */
@WebMvcTest(controllers = UserController.class,
        properties = "jwt.secret=test-secret-for-unit-tests-only-0123456789")
@Import({SecurityConfig.class, JwtConfig.class})
class UserControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenIssuer jwtTokenIssuer;

    @Autowired
    JwtEncoder jwtEncoder;

    @MockitoBean
    UserService userService;

    @Test
    void 토큰_없이_호출하면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 다른_키로_서명한_토큰이면_401_INVALID_TOKEN() throws Exception {
        var otherKey = new SecretKeySpec(
                "another-secret-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var otherEncoder = NimbusJwtEncoder.withSecretKey(otherKey).algorithm(MacAlgorithm.HS256).build();
        String forgedToken = new JwtTokenIssuer(otherEncoder, Duration.ofHours(1)).issue(7L, "USER").value();

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + forgedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void 만료된_토큰이면_401_INVALID_TOKEN() throws Exception {
        // 검증 시 60초 시계 오차를 허용하므로 그보다 충분히 이전에 만료된 토큰을 만든다.
        Instant issuedAt = Instant.now().minus(Duration.ofMinutes(10));
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject("7")
                .claim("role", "USER")
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(Duration.ofMinutes(5)))
                .build();
        JwsHeader jwsHeader = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String expiredToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, claims)).getTokenValue();

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void 유효한_토큰이면_토큰의_user_id로_내_정보를_조회한다() throws Exception {
        given(userService.getUser(7L)).willReturn(
                new UserInfo(7L, "user@example.com", "홍길동", "USER", LocalDateTime.of(2026, 12, 1, 9, 0)));
        String token = jwtTokenIssuer.issue(7L, "USER").value();

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.email").value("user@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-01T09:00:00"));
    }
}
