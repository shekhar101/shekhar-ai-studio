package com.shekhar.ai.studio.dto;

import com.shekhar.ai.studio.entity.Role;

public record UserDto(
        Long id,
        String username,
        String email,
        Role role
) {
}
