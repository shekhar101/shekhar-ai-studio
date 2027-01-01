package com.shekhar.ai.studio.dto;

import jakarta.validation.constraints.NotBlank;

public record RenameConversationRequest(
        @NotBlank String title
) {
}
