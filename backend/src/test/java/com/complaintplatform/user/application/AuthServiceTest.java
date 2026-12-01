package com.complaintplatform.user.application;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.common.security.IssuedToken;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.user.UserInfo;
import com.complaintplatform.user.domain.User;
import com.complaintplatform.user.domain.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    UserRepository userRepository;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    JwtTokenIssuer jwtTokenIssuer;

    @InjectMocks
    AuthService authService;

    @Test
    void 가입하면_이메일은_소문자로_비밀번호는_해시로_저장한다() {
        given(userRepository.existsByEmail("user@example.com")).willReturn(false);
        given(passwordEncoder.encode("password1234")).willReturn("hashed");
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));

        UserInfo result = authService.signup(" User@Example.COM ", "password1234", " 홍길동 ");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        then(userRepository).should().save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("user@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getValue().getName()).isEqualTo("홍길동");
        assertThat(result.role()).isEqualTo("USER");
    }

    @Test
    void 이미_가입된_이메일이면_DUPLICATE_EMAIL() {
        given(userRepository.existsByEmail("user@example.com")).willReturn(true);

        assertThatThrownBy(() -> authService.signup("user@example.com", "password1234", "홍길동"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_EMAIL);
        then(userRepository).should(never()).save(any());
    }

    @Test
    void 동시_가입으로_UNIQUE_제약에_걸려도_DUPLICATE_EMAIL() {
        given(userRepository.existsByEmail("user@example.com")).willReturn(false);
        given(passwordEncoder.encode("password1234")).willReturn("hashed");
        given(userRepository.save(any(User.class))).willThrow(new DataIntegrityViolationException("uk_users_email"));

        assertThatThrownBy(() -> authService.signup("user@example.com", "password1234", "홍길동"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_EMAIL);
    }

    @Test
    void 비밀번호가_72바이트를_넘으면_PASSWORD_TOO_LONG() {
        String tooLong = "가".repeat(25); // 한글은 UTF-8로 3바이트 → 75바이트

        assertThatThrownBy(() -> authService.signup("user@example.com", tooLong, "홍길동"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_TOO_LONG);
        then(passwordEncoder).shouldHaveNoInteractions();
    }

    @Test
    void 로그인에_성공하면_user_id와_role로_토큰을_발급한다() {
        User user = User.create("user@example.com", "hashed", "홍길동");
        given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(user));
        given(passwordEncoder.matches("password1234", "hashed")).willReturn(true);
        given(jwtTokenIssuer.issue(user.getId(), "USER")).willReturn(new IssuedToken("token", 3600));

        IssuedToken token = authService.login("USER@example.com", "password1234");

        assertThat(token.value()).isEqualTo("token");
    }

    @Test
    void 비밀번호가_틀리면_INVALID_CREDENTIALS() {
        User user = User.create("user@example.com", "hashed", "홍길동");
        given(userRepository.findByEmail("user@example.com")).willReturn(Optional.of(user));
        given(passwordEncoder.matches("wrong-password", "hashed")).willReturn(false);

        assertThatThrownBy(() -> authService.login("user@example.com", "wrong-password"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        then(jwtTokenIssuer).shouldHaveNoInteractions();
    }

    @Test
    void 없는_이메일이면_INVALID_CREDENTIALS() {
        given(userRepository.findByEmail("nobody@example.com")).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login("nobody@example.com", "password1234"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }
}
