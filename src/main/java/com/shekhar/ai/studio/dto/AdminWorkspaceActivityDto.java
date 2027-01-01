package com.shekhar.ai.studio.dto;

import java.util.List;

public record AdminWorkspaceActivityDto(
        List<UserWorkspaceSummaryDto> users,
        List<GuestSessionSummaryDto> guestSessions
) {
}
