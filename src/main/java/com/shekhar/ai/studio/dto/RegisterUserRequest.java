package com.shekhar.ai.studio.dto;

import com.shekhar.ai.studio.entity.Role;

public record RegisterUserRequest(
        String username,
        String email,
        String password
) {
}
