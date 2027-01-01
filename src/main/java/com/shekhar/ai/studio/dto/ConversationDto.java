package com.shekhar.ai.studio.dto;

import com.shekhar.ai.studio.entity.Conversation;

import java.time.LocalDateTime;

public record ConversationDto(
        String id,
        String title,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ConversationDto from(Conversation conversation) {
        return new ConversationDto(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt()
        );
    }
}
