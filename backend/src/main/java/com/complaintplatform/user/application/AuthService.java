package com.complaintplatform.user.application;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.common.security.IssuedToken;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.user.UserInfo;
import com.complaintplatform.user.domain.User;
import com.complaintplatform.user.domain.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 회원가입과 로그인. user 모듈 안(AuthController)에서만 쓴다.
 */
@Service
@Transactional(readOnly = true)
public class AuthService {

    /** BCrypt는 비밀번호 앞 72바이트까지만 쓰고, 넘으면 예외가 난다. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenIssuer jwtTokenIssuer;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtTokenIssuer jwtTokenIssuer) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenIssuer = jwtTokenIssuer;
    }

    @Transactional
    public UserInfo signup(String email, String password, String name) {
        if (exceedsBcryptLimit(password)) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_LONG);
        }
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
        try {
            User user = userRepository.save(
                    User.create(normalizedEmail, passwordEncoder.encode(password), name.trim()));
            return user.toUserInfo();
        } catch (DataIntegrityViolationException e) {
            // 같은 이메일로 동시에 가입하면 위 확인을 둘 다 통과한 뒤 UNIQUE 제약에서 걸린다.
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
    }

    /** 이메일이 없든 비밀번호가 틀리든 같은 에러를 준다 (가입 여부를 알려주지 않기 위해). */
    public IssuedToken login(String email, String password) {
        User user = userRepository.findByEmail(normalizeEmail(email))
                .filter(found -> !exceedsBcryptLimit(password)
                        && passwordEncoder.matches(password, found.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        return jwtTokenIssuer.issue(user.getId(), user.getRole().name());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean exceedsBcryptLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}
