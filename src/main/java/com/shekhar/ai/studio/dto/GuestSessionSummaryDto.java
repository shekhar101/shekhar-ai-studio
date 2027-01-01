package com.shekhar.ai.studio.dto;

public record GuestSessionSummaryDto(
        String sessionRef,
        int chatCount,
        int documentCount
) {
}
