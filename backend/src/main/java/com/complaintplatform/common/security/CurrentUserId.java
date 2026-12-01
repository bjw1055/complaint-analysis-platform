package com.complaintplatform.common.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러의 Long 파라미터에 붙이면 JWT에서 꺼낸 로그인 사용자 ID(user_id)가 들어온다.
 * 사용자는 이 ID로만 다룬다 (docs/design/MSA_MIGRATION.md).
 *
 * <pre>{@code
 * @GetMapping("/me")
 * public UserResponse me(@CurrentUserId Long userId) { ... }
 * }</pre>
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentUserId {
}
