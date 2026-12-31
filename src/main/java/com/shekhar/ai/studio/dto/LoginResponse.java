package com.shekhar.ai.studio.dto;

public record LoginResponse(
        String accessToken,
        UserDto user
) {
}
