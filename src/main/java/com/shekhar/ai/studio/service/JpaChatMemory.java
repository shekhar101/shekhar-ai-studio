package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.ChatMessage;
import com.shekhar.ai.studio.entity.Conversation;
import com.shekhar.ai.studio.entity.MessageType;
import com.shekhar.ai.studio.repository.ChatMessageRepository;
import com.shekhar.ai.studio.repository.ConversationRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class JpaChatMemory implements ChatMemory {

    private final ChatMessageRepository chatMessageRepository;
    private final ConversationRepository conversationRepository;
    private final GuestWorkspaceService guestWorkspaceService;

    @Transactional
    @Override
    public void add(String conversationId, List<Message> messages) {

        if (messages == null || messages.isEmpty()) {
            return;
        }

        GuestWorkspaceService.GuestMemoryKey guestKey = guestWorkspaceService.parseMemoryKey(conversationId);
        if (guestKey != null) {
            guestWorkspaceService.addMessages(guestKey.sessionId(), guestKey.conversationId(), messages);
            return;
        }

//        get or create a new conversation

        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new IllegalStateException(
                        "Conversation must exist before chat memory can be updated: " + conversationId));


        for (Message msg : messages) {
            MessageType type = switch (msg.getMessageType()) {
                case USER -> MessageType.USER;
                case ASSISTANT -> MessageType.ASSISTANT;
                case SYSTEM -> MessageType.SYSTEM;
                default -> MessageType.USER;
            };


            ChatMessage chatMessage = ChatMessage.builder()
                    .conversation(conversation)
                    .messageType(type)
                    .content(msg.getText())
                    .createdAt(LocalDateTime.now())
                    .build();


            chatMessageRepository.save(chatMessage);


        }

        conversation.setUpdatedAt(LocalDateTime.now());
        conversationRepository.save(conversation);


    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> get(String conversationId) {
        GuestWorkspaceService.GuestMemoryKey guestKey = guestWorkspaceService.parseMemoryKey(conversationId);
        if (guestKey != null) {
            return guestWorkspaceService.getRecentMessages(guestKey.sessionId(), guestKey.conversationId(), 10);
        }

        List<ChatMessage> all = chatMessageRepository.findLastNMessages(conversationId,10);
        if (all.isEmpty()) {
            return Collections.emptyList();
        }

        all.sort(Comparator.comparing(ChatMessage::getCreatedAt));


        List<Message> springAIMessages = new ArrayList<>();
        for (ChatMessage chatMessage : all) {
            switch (chatMessage.getMessageType()) {
                case USER -> springAIMessages.add(new UserMessage(chatMessage.getContent()));
                case ASSISTANT -> springAIMessages.add(new AssistantMessage(chatMessage.getContent()));
                case SYSTEM -> springAIMessages.add(new SystemMessage(chatMessage.getContent()));
            }
        }

        return springAIMessages;


    }

    @Override
    public void clear(String conversationId) {
        GuestWorkspaceService.GuestMemoryKey guestKey = guestWorkspaceService.parseMemoryKey(conversationId);
        if (guestKey != null) {
            guestWorkspaceService.clearMessages(guestKey.sessionId(), guestKey.conversationId());
            return;
        }
        chatMessageRepository.deleteByConversation_Id(conversationId);

    }
}
