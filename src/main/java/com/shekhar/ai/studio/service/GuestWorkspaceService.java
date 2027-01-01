package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.ChatMessageDto;
import com.shekhar.ai.studio.dto.ConversationDto;
import com.shekhar.ai.studio.dto.GuestSessionSummaryDto;
import com.shekhar.ai.studio.entity.*;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
@RequiredArgsConstructor
public class GuestWorkspaceService {

    public static final String SESSION_HEADER = "X-Guest-Session";
    private static final String MEMORY_KEY_PREFIX = "guest-session::";
    private static final Duration SESSION_TIMEOUT = Duration.ofMinutes(30);

    private final EmbeddingModel embeddingModel;
    private final Map<String, GuestWorkspace> workspaces = new ConcurrentHashMap<>();

    public static boolean isGuest(User user) {
        return user != null && user.isGuest();
    }

    private GuestWorkspace getWorkspace(String sessionId) {
        String normalizedSessionId = normalizeSessionId(sessionId);
        removeExpiredWorkspaces();
        return workspaces.compute(normalizedSessionId, (key, workspace) -> {
            if (workspace == null || workspace.isExpired()) {
                return new GuestWorkspace(SimpleVectorStore.builder(embeddingModel).build());
            }
            workspace.touch();
            return workspace;
        });
    }

    public String memoryKey(String sessionId, String conversationId) {
        return MEMORY_KEY_PREFIX + normalizeSessionId(sessionId) + "::" + conversationId;
    }

    public GuestMemoryKey parseMemoryKey(String memoryKey) {
        if (memoryKey == null || !memoryKey.startsWith(MEMORY_KEY_PREFIX)) {
            return null;
        }
        int sessionEnd = memoryKey.indexOf("::", MEMORY_KEY_PREFIX.length());
        if (sessionEnd < 0 || sessionEnd + 2 >= memoryKey.length()) {
            return null;
        }
        String sessionId = normalizeSessionId(memoryKey.substring(MEMORY_KEY_PREFIX.length(), sessionEnd));
        return new GuestMemoryKey(sessionId, memoryKey.substring(sessionEnd + 2));
    }

    public Conversation ensureConversation(
            String sessionId,
            String conversationId,
            String title,
            User guest
    ) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            Conversation existing = workspace.conversations.get(conversationId);
            if (existing != null) {
                return existing;
            }
            LocalDateTime now = LocalDateTime.now();
            Conversation conversation = Conversation.builder()
                    .id(conversationId)
                    .title(title)
                    .user(guest)
                    .createdAt(now)
                    .updatedAt(now)
                    .messages(new ArrayList<>())
                    .build();
            workspace.conversations.put(conversationId, conversation);
            return conversation;
        }
    }

    public Conversation requireConversation(String sessionId, String conversationId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            Conversation conversation = workspace.conversations.get(conversationId);
            if (conversation == null) {
                throw new ResourceNotFoundException("Conversation not found");
            }
            return conversation;
        }
    }

    public List<ConversationDto> listConversations(String sessionId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            return workspace.conversations.values().stream()
                    .sorted(Comparator.comparing(Conversation::getUpdatedAt).reversed())
                    .map(ConversationDto::from)
                    .toList();
        }
    }

    public List<ChatMessageDto> listMessages(String sessionId, String conversationId) {
        Conversation conversation = requireConversation(sessionId, conversationId);
        synchronized (conversation) {
            return conversation.getMessages().stream()
                    .sorted(Comparator.comparing(ChatMessage::getCreatedAt))
                    .map(ChatMessageDto::from)
                    .toList();
        }
    }

    public List<Message> getRecentMessages(String sessionId, String conversationId, int count) {
        Conversation conversation = requireConversation(sessionId, conversationId);
        synchronized (conversation) {
            List<ChatMessage> messages = conversation.getMessages().stream()
                    .sorted(Comparator.comparing(ChatMessage::getCreatedAt))
                    .toList();
            int start = Math.max(0, messages.size() - count);
            return messages.subList(start, messages.size()).stream()
                    .map(GuestWorkspaceService::toChatMessage)
                    .toList();
        }
    }

    public void addMessages(String sessionId, String conversationId, List<Message> messages) {
        Conversation conversation = requireConversation(sessionId, conversationId);
        synchronized (conversation) {
            for (Message message : messages) {
                MessageType messageType = switch (message.getMessageType()) {
                    case USER -> MessageType.USER;
                    case ASSISTANT -> MessageType.ASSISTANT;
                    case SYSTEM -> MessageType.SYSTEM;
                    default -> MessageType.USER;
                };
                conversation.getMessages().add(ChatMessage.builder()
                        .id(GuestWorkspace.nextMessageId())
                        .conversation(conversation)
                        .messageType(messageType)
                        .content(message.getText())
                        .createdAt(LocalDateTime.now())
                        .build());
            }
            conversation.setUpdatedAt(LocalDateTime.now());
        }
    }

    public void clearMessages(String sessionId, String conversationId) {
        Conversation conversation = requireConversation(sessionId, conversationId);
        synchronized (conversation) {
            conversation.getMessages().clear();
        }
    }

    public void renameConversation(String sessionId, String conversationId, String title) {
        Conversation conversation = requireConversation(sessionId, conversationId);
        synchronized (conversation) {
            conversation.setTitle(title);
            conversation.setUpdatedAt(LocalDateTime.now());
        }
    }

    public void deleteConversation(String sessionId, String conversationId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            if (workspace.conversations.remove(conversationId) == null) {
                throw new ResourceNotFoundException("Conversation not found");
            }
        }
    }

    public boolean hasDocumentContent(String sessionId, String contentHash) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            return workspace.documents.values().stream()
                    .anyMatch(document -> contentHash.equals(document.getContentHash()));
        }
    }

    public void addDocument(String sessionId, DocumentMetadata metadata, List<String> vectorIds) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            workspace.documents.put(metadata.getId(), metadata);
            workspace.documentVectorIds.put(metadata.getId(), List.copyOf(vectorIds));
        }
    }

    public List<DocumentMetadata> listDocuments(String sessionId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            return workspace.documents.values().stream()
                    .sorted(Comparator.comparing(DocumentMetadata::getCreatedAt).reversed())
                    .toList();
        }
    }

    public List<GuestSessionSummaryDto> listWorkspaceSummaries() {
        removeExpiredWorkspaces();
        return workspaces.entrySet().stream()
                .map(entry -> {
                    GuestWorkspace workspace = entry.getValue();
                    synchronized (workspace) {
                        return new GuestSessionSummaryDto(
                                sessionReference(entry.getKey()),
                                workspace.conversations.size(),
                                workspace.documents.size()
                        );
                    }
                })
                .sorted(Comparator.comparing(GuestSessionSummaryDto::sessionRef))
                .toList();
    }

    private String sessionReference(String sessionId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(sessionId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    public DocumentMetadata requireDocument(String sessionId, UUID documentId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        synchronized (workspace) {
            DocumentMetadata metadata = workspace.documents.get(documentId);
            if (metadata == null) {
                throw new ResourceNotFoundException("Document with given id not found !!");
            }
            return metadata;
        }
    }

    public void deleteDocument(String sessionId, UUID documentId) {
        GuestWorkspace workspace = getWorkspace(sessionId);
        List<String> vectorIds;
        synchronized (workspace) {
            if (!workspace.documents.containsKey(documentId)) {
                throw new ResourceNotFoundException("Document with given id not found !!");
            }
            vectorIds = workspace.documentVectorIds.getOrDefault(documentId, List.of());
            if (!vectorIds.isEmpty()) {
                workspace.vectorStore.delete(vectorIds);
            }
            workspace.documentVectorIds.remove(documentId);
            workspace.documents.remove(documentId);
        }
    }

    private String normalizeSessionId(String sessionId) {
        try {
            return UUID.fromString(sessionId).toString();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("A valid guest session ID is required.");
        }
    }

    @Scheduled(fixedDelay = 60_000)
    void removeExpiredWorkspaces() {
        workspaces.entrySet().removeIf(entry -> entry.getValue().isExpired());
    }

    private static Message toChatMessage(ChatMessage message) {
        return switch (message.getMessageType()) {
            case USER -> new UserMessage(message.getContent());
            case ASSISTANT -> new AssistantMessage(message.getContent());
            case SYSTEM -> new SystemMessage(message.getContent());
        };
    }

    public record GuestMemoryKey(String sessionId, String conversationId) {
    }

    private static final class GuestWorkspace {
        private static final AtomicLong MESSAGE_IDS = new AtomicLong();

        private final VectorStore vectorStore;
        private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
        private final Map<UUID, DocumentMetadata> documents = new ConcurrentHashMap<>();
        private final Map<UUID, List<String>> documentVectorIds = new ConcurrentHashMap<>();
        private volatile long lastAccessMillis = System.currentTimeMillis();

        private GuestWorkspace(VectorStore vectorStore) {
            this.vectorStore = vectorStore;
        }

        private void touch() {
            lastAccessMillis = System.currentTimeMillis();
        }

        private boolean isExpired() {
            return System.currentTimeMillis() - lastAccessMillis > SESSION_TIMEOUT.toMillis();
        }

        private static long nextMessageId() {
            return MESSAGE_IDS.incrementAndGet();
        }
    }

    public VectorStore vectorStore(String sessionId) {
        return getWorkspace(sessionId).vectorStore;
    }
}
