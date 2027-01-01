package com.shekhar.ai.studio.dto;

import com.shekhar.ai.studio.entity.ChatMessage;
import com.shekhar.ai.studio.entity.MessageType;

import java.time.LocalDateTime;

public record ChatMessageDto(
        String id,
        MessageType messageType,
        String content,
        LocalDateTime createdAt
) {
    public static ChatMessageDto from(ChatMessage message) {
        return new ChatMessageDto(
                String.valueOf(message.getId()),
                message.getMessageType(),
                message.getContent(),
                message.getCreatedAt()
        );
    }
}
