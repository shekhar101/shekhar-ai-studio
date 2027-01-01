package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.GuestSessionSummaryDto;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.embedding.EmbeddingModel;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class GuestWorkspaceServiceTest {

    @Test
    void keepsGuestDocumentsAndChatsSeparateBySession() {
        GuestWorkspaceService service = new GuestWorkspaceService(mock(EmbeddingModel.class));
        User guest = User.builder().guest(true).build();
        String firstSession = UUID.randomUUID().toString();
        String secondSession = UUID.randomUUID().toString();
        UUID documentId = UUID.randomUUID();

        service.ensureConversation(firstSession, "chat-1", "Question", guest);
        service.addMessages(firstSession, "chat-1", java.util.List.of(new UserMessage("Question")));
        service.addDocument(firstSession, DocumentMetadata.builder()
                .id(documentId)
                .filename("notes.txt")
                .contentHash("content-hash")
                .createdAt(LocalDateTime.now())
                .build(), java.util.List.of());

        assertEquals(1, service.listConversations(firstSession).size());
        assertEquals(1, service.listMessages(firstSession, "chat-1").size());
        assertEquals(1, service.listDocuments(firstSession).size());
        assertTrue(service.listConversations(secondSession).isEmpty());
        assertTrue(service.listDocuments(secondSession).isEmpty());
        assertThrows(ResourceNotFoundException.class,
                () -> service.listMessages(secondSession, "chat-1"));
        assertThrows(ResourceNotFoundException.class,
                () -> service.requireDocument(secondSession, documentId));
    }

    @Test
    void roundTripsGuestMemoryKeysWithoutMixingSessions() {
        GuestWorkspaceService service = new GuestWorkspaceService(mock(EmbeddingModel.class));
        String sessionId = UUID.randomUUID().toString();
        String memoryKey = service.memoryKey(sessionId, "chat-1");

        GuestWorkspaceService.GuestMemoryKey parsed = service.parseMemoryKey(memoryKey);

        assertEquals(sessionId, parsed.sessionId());
        assertEquals("chat-1", parsed.conversationId());
        assertNull(service.parseMemoryKey("chat-1"));
    }

    @Test
    void summarizesEachGuestSessionSeparatelyWithoutExposingSessionIds() {
        GuestWorkspaceService service = new GuestWorkspaceService(mock(EmbeddingModel.class));
        User guest = User.builder().guest(true).build();
        String firstSession = UUID.randomUUID().toString();
        String secondSession = UUID.randomUUID().toString();

        service.ensureConversation(firstSession, "chat-1", "Question", guest);
        service.addDocument(firstSession, DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .createdAt(LocalDateTime.now())
                .build(), List.of());
        service.ensureConversation(secondSession, "chat-2", "Another question", guest);

        List<GuestSessionSummaryDto> summaries = service.listWorkspaceSummaries();

        assertEquals(2, summaries.size());
        assertTrue(summaries.stream().anyMatch(summary ->
                summary.chatCount() == 1 && summary.documentCount() == 1));
        assertTrue(summaries.stream().anyMatch(summary ->
                summary.chatCount() == 1 && summary.documentCount() == 0));
        assertTrue(summaries.stream().noneMatch(summary ->
                summary.sessionRef().equals(firstSession) || summary.sessionRef().equals(secondSession)));
    }
}
