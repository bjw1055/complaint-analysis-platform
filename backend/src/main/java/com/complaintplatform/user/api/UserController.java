package com.complaintplatform.user.api;

import com.complaintplatform.common.security.CurrentUserId;
import com.complaintplatform.user.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public UserResponse me(@CurrentUserId Long userId) {
        return UserResponse.from(userService.getUser(userId));
    }
}
