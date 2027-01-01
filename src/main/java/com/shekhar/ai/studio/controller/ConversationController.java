package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.dto.ApiResponse;
import com.shekhar.ai.studio.dto.ChatMessageDto;
import com.shekhar.ai.studio.dto.ConversationDto;
import com.shekhar.ai.studio.dto.RenameConversationRequest;
import com.shekhar.ai.studio.entity.Conversation;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.ChatMessageRepository;
import com.shekhar.ai.studio.repository.ConversationRepository;
import com.shekhar.ai.studio.service.GuestWorkspaceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final GuestWorkspaceService guestWorkspaceService;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<ConversationDto>>> listConversations(
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        List<ConversationDto> conversations = GuestWorkspaceService.isGuest(user)
                ? guestWorkspaceService.listConversations(guestSessionId)
                : conversationRepository.findByUserOrderByUpdatedAtDesc(user)
                        .stream()
                        .map(ConversationDto::from)
                        .toList();

        return ResponseEntity.ok(response(conversations, "Conversation history loaded"));
    }

    @GetMapping("/{conversationId}/messages")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<ChatMessageDto>>> getMessages(
            @PathVariable String conversationId,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        if (GuestWorkspaceService.isGuest(user)) {
            return ResponseEntity.ok(response(
                    guestWorkspaceService.listMessages(guestSessionId, conversationId),
                    "Conversation messages loaded"));
        }
        requireConversation(conversationId, user);
        List<ChatMessageDto> messages = chatMessageRepository
                .findByConversation_IdOrderByCreatedAtAsc(conversationId)
                .stream()
                .map(ChatMessageDto::from)
                .toList();

        return ResponseEntity.ok(response(messages, "Conversation messages loaded"));
    }

    @PatchMapping("/{conversationId}")
    @Transactional
    public ResponseEntity<ApiResponse<ConversationDto>> renameConversation(
            @PathVariable String conversationId,
            @Valid @RequestBody RenameConversationRequest request,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        if (GuestWorkspaceService.isGuest(user)) {
            guestWorkspaceService.renameConversation(guestSessionId, conversationId, request.title().trim());
            Conversation conversation = guestWorkspaceService.requireConversation(guestSessionId, conversationId);
            return ResponseEntity.ok(response(ConversationDto.from(conversation), "Conversation renamed"));
        }
        Conversation conversation = requireConversation(conversationId, user);
        conversation.setTitle(request.title().trim());
        conversation.setUpdatedAt(LocalDateTime.now());

        return ResponseEntity.ok(response(ConversationDto.from(conversation), "Conversation renamed"));
    }

    @DeleteMapping("/{conversationId}")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> deleteConversation(
            @PathVariable String conversationId,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        if (GuestWorkspaceService.isGuest(user)) {
            guestWorkspaceService.deleteConversation(guestSessionId, conversationId);
            return ResponseEntity.ok(response(null, "Conversation deleted"));
        }
        Conversation conversation = requireConversation(conversationId, user);
        conversationRepository.delete(conversation);

        return ResponseEntity.ok(response(null, "Conversation deleted"));
    }

    private Conversation requireConversation(String conversationId, User user) {
        return conversationRepository.findByIdAndUser(conversationId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
    }

    private <T> ApiResponse<T> response(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .timestamp(LocalDateTime.now())
                .build();
    }
}
