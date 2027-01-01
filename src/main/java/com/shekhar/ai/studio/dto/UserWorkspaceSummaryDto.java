package com.shekhar.ai.studio.dto;

public record UserWorkspaceSummaryDto(
        Long id,
        String username,
        Long chatCount,
        Long documentCount
) {
}
