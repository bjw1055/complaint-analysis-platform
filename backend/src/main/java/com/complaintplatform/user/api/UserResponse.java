package com.complaintplatform.user.api;

import com.complaintplatform.user.UserInfo;

import java.time.LocalDateTime;

public record UserResponse(Long id, String email, String name, String role, LocalDateTime createdAt) {

    public static UserResponse from(UserInfo user) {
        return new UserResponse(user.id(), user.email(), user.name(), user.role(), user.createdAt());
    }
}
