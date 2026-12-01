package com.complaintplatform.user.api;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.common.security.IssuedToken;
import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.SecurityConfig;
import com.complaintplatform.user.UserInfo;
import com.complaintplatform.user.application.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthController.class,
        properties = "jwt.secret=test-secret-for-unit-tests-only-0123456789")
@Import({SecurityConfig.class, JwtConfig.class})
class AuthControllerTest {

    private static final String SIGNUP_BODY = """
            {"email": "user@example.com", "password": "password1234", "name": "홍길동"}
            """;
    private static final String LOGIN_BODY = """
            {"email": "user@example.com", "password": "password1234"}
            """;

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    AuthService authService;

    @Test
    void 회원가입에_성공하면_201과_사용자_정보() throws Exception {
        given(authService.signup("user@example.com", "password1234", "홍길동")).willReturn(
                new UserInfo(1L, "user@example.com", "홍길동", "USER", LocalDateTime.of(2026, 12, 1, 9, 0)));

        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(SIGNUP_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("user@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void 이미_가입된_이메일이면_409_DUPLICATE_EMAIL() throws Exception {
        given(authService.signup(anyString(), anyString(), anyString()))
                .willThrow(new BusinessException(ErrorCode.DUPLICATE_EMAIL));

        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(SIGNUP_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void 입력값이_잘못되면_400과_필드별_오류() throws Exception {
        String invalidBody = """
                {"email": "not-an-email", "password": "short", "name": ""}
                """;

        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
        then(authService).shouldHaveNoInteractions();
    }

    @Test
    void 요청_본문이_JSON이_아니면_400() throws Exception {
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void 로그인에_성공하면_Bearer_토큰() throws Exception {
        given(authService.login("user@example.com", "password1234")).willReturn(new IssuedToken("token-value", 3600));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("token-value"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    void 로그인에_실패하면_401_INVALID_CREDENTIALS() throws Exception {
        given(authService.login(anyString(), anyString()))
                .willThrow(new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }
}
