package com.shekhar.ai.studio.service;


import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.dto.*;
import com.shekhar.ai.studio.entity.Conversation;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.exception.DocumentProcessingException;
import com.shekhar.ai.studio.exception.AiProviderErrors;
import com.shekhar.ai.studio.repository.ConversationRepository;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RagService {
    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private final VectorStore vectorStore;
    private final AppProperties appProperties;
    private final ChatModelRouter chatModelRouter;

    private final ConversationRepository conversationRepository;
    private final GuestWorkspaceService guestWorkspaceService;
    private final EmbeddingQuotaLimiter embeddingQuotaLimiter;


    private void ensureConversationExists(
            String conversationId,
            User user,
            @NotBlank(message = "Question cannot be empty") String question,
            String guestSessionId
    ) {
        if (GuestWorkspaceService.isGuest(user)) {
            guestWorkspaceService.ensureConversation(
                    guestSessionId,
                    conversationId,
                    question.length() > 50 ? question.substring(0, 47) + "....." : question,
                    user
            );
            return;
        }

        var existingConversation = conversationRepository.findById(conversationId);
        if (existingConversation.isPresent()) {
            if (!existingConversation.get().getUser().getId().equals(user.getId())) {
                throw new ResourceNotFoundException("Conversation not found");
            }
            return;
        }

        String title = question.length() > 50 ? question.substring(0, 47) + "....." : question;
        conversationRepository.save(
                Conversation.builder().id(conversationId)
                        .title(title)
                        .user(user)
                        .createdAt(LocalDateTime.now())
                        .updatedAt(LocalDateTime.now())
                        .build()
        );

    }

    private String memoryConversationId(User user, String guestSessionId, String conversationId) {
        return GuestWorkspaceService.isGuest(user)
                ? guestWorkspaceService.memoryKey(guestSessionId, conversationId)
                : conversationId;
    }

    // this streams
    public Flux<ServerSentEvent<Object>> streamQuestionAnswer(
            ChatRequestDto requestDto,
            User user,
            String guestSessionId
    ) {
        log.info("Streaming query: '{}'", requestDto.getQuestion());
        ChatClient chatClient = chatModelRouter.getClient(requestDto.getModel());
        String conversationId = requestDto.getConversationId() != null ? requestDto.getConversationId() : UUID.randomUUID().toString();
        requestDto.setConversationId(conversationId);
        ensureConversationExists(conversationId, user, requestDto.getQuestion(), guestSessionId);

        List<Document> relevantDocuments = retrieveRelevantDocuments(
                requestDto.getQuestion(),
                requestDto.getDocumentId(),
                requestDto.getTopK(),
                requestDto.getMinSimilarity(),
                user,
                guestSessionId
        );
        List<CitationDto> citations = relevantDocuments.stream().map(this::mapToCitation).toList();
        String contextText = buildContextString(relevantDocuments);
//        String userPrompt = buildPrompt(requestDto.getQuestion(), contextText);
        Flux<ServerSentEvent<Object>> citationEvent = Flux.just(
                ServerSentEvent.builder((Object) citations).event("citations").build()
        );
        Flux<ServerSentEvent<Object>> answerStream = chatClient.prompt()
                .system(s -> s.param("doc_context", contextText)
                        .param("current_date", currentDate(requestDto.getTimeZone())))
                .user(requestDto.getQuestion())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID,
                        memoryConversationId(user, guestSessionId, conversationId)))
                .stream()
                .content()
                .map(token -> ServerSentEvent.builder((Object) token).build());
        return citationEvent.concatWith(answerStream)
                .concatWith(Flux.defer(() -> {
                    return Flux.just(ServerSentEvent.builder((Object) "[DONE]").build());
                }))
                .onErrorResume(error -> {
                    logProviderFailure("Answer stream", conversationId, requestDto.getModel(), error);
                    return Flux.just(
                            ServerSentEvent.builder((Object) answerErrorMessage(
                                            error,
                                            "Answer stream failed. Check backend logs."
                                    ))
                                    .event("error")
                                    .build(),
                            ServerSentEvent.builder((Object) "[DONE]").build()
                    );
                });


    }

    public Flux<ServerSentEvent<Object>> streamImageQuestionAnswer(
            String question,
            MultipartFile[] files,
            String conversationId,
            String timeZone,
            String model,
            User user,
            String guestSessionId
    ) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question cannot be empty");
        }
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("At least one image is required");
        }
        ChatClient chatClient = chatModelRouter.getClient(model);
        String resolvedConversationId = conversationId != null ? conversationId : UUID.randomUUID().toString();
        ensureConversationExists(resolvedConversationId, user, question, guestSessionId);

        Media[] media = new Media[files.length];
        for (int i = 0; i < files.length; i++) {
            MultipartFile file = files[i];
            if (file.isEmpty()) {
                throw new IllegalArgumentException("An attached image is empty");
            }
            if (file.getContentType() == null || !file.getContentType().startsWith("image/")) {
                throw new IllegalArgumentException("Only image files are supported");
            }
            try {
                ByteArrayResource resource = new ByteArrayResource(file.getBytes()) {
                    @Override
                    public String getFilename() {
                        return file.getOriginalFilename();
                    }
                };
                media[i] = new Media(MimeTypeUtils.parseMimeType(file.getContentType()), resource);
            } catch (Exception e) {
                throw new DocumentProcessingException("Failed to read attached image", e);
            }
        }

        Flux<ServerSentEvent<Object>> answerStream = chatClient.prompt()
                .system(s -> s.param("doc_context", "")
                        .param("current_date", currentDate(timeZone)))
                .user(u -> u.text(question).media(media))
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID,
                        memoryConversationId(user, guestSessionId, resolvedConversationId)))
                .stream()
                .content()
                .map(token -> ServerSentEvent.builder((Object) token).build());

        return answerStream
                .concatWith(Flux.just(ServerSentEvent.builder((Object) "[DONE]").build()))
                .onErrorResume(error -> {
                    logProviderFailure("Image answer stream", resolvedConversationId, model, error);
                    return Flux.just(
                            ServerSentEvent.builder((Object) answerErrorMessage(
                                            error,
                                            "Image answer failed. Check that the configured chat model supports vision."
                                    ))
                                    .event("error")
                                    .build(),
                            ServerSentEvent.builder((Object) "[DONE]").build()
                    );
                });
    }

    private void logProviderFailure(String operation, String conversationId, String requestedModel, Throwable error) {
        if (AiProviderErrors.isUsageLimitExceeded(error)) {
            String model = requestedModel == null || requestedModel.isBlank()
                    ? appProperties.getChat().getDefaultModel()
                    : requestedModel;
            log.warn("AI_PROVIDER_RATE_LIMIT operation='{}' conversation='{}' model='{}'",
                    operation, conversationId, model);
        } else {
            log.error("{} failed for conversation '{}'", operation, conversationId, error);
        }
    }

    static String answerErrorMessage(Throwable error, String fallbackMessage) {
        return AiProviderErrors.isUsageLimitExceeded(error)
                ? AiProviderErrors.USAGE_LIMIT_MESSAGE
                : fallbackMessage;
    }

    private String currentDate(String timeZone) {
        ZoneId zone = ZoneId.systemDefault();
        if (timeZone != null && !timeZone.isBlank()) {
            try {
                zone = ZoneId.of(timeZone);
            } catch (DateTimeException e) {
                log.warn("Invalid client time zone '{}'; using server time zone", timeZone);
            }
        }
        return LocalDate.now(zone).toString() + " (" + zone + ")";
    }


    private String buildPrompt(@NotBlank(message = "Question cannot be empty") String question, String contextText) {

        if (contextText != null && !contextText.isBlank()) {
            return String.format("""
                           Document Context:
                           ---------------------
                           %s
                           ---------------------                                        
                           User Message / Question: %s             
                           Instructions:
                           - If the user's question relates to the document context above, prioritize answering using that context and reference key sections.
                           - If the user is asking a general question, greeting, or discussing topics beyond the document context, respond helpfully and conversationally using your general knowledge while weaving in relevant document context if applicable
                    
                    """, contextText, question);
        } else {
            return String.format("""
                       User Message / Question:
                       %s                         
                       Instructions:
                          - Respond helpfully, accurately, and conversationally to the user's message using your broad knowledge base.
                    
                    """, question);
        }


    }

    private String buildContextString(List<Document> similarDocuments) {
        if (similarDocuments == null || similarDocuments.isEmpty()) {
            return "";
        }
        return similarDocuments.stream().map(doc -> {
            String fileName = (String) doc.getMetadata().getOrDefault("fileName", "Unknown File");
            Object page = doc.getMetadata().getOrDefault("pageNumber", "N/A");
            return String.format("[Source: %s | Page: %s]\n%s", fileName, page, doc.getText());
        }).collect(Collectors.joining("\n\n---\n\n"));

    }

    public SearchResultDto searchSimilarChunks(SearchRequestDto request, User user, String guestSessionId) {

        java.util.List<Document> matchedDocs = retrieveRelevantDocuments(
                request.getQuery(),
                request.getDocumentId(),
                request.getTopK(),
                request.getSimilaritySearch(),
                user,
                guestSessionId
        );

        List<CitationDto> citations = matchedDocs.stream().map(this::mapToCitation).toList();

        return SearchResultDto.builder().query(request.getQuery()).totalMatches(citations.size()).matches(citations).build();

    }


    private CitationDto mapToCitation(Document document) {

        Map<String, Object> meta = document.getMetadata();
        UUID docId = null;
        if (meta.get("documentId") != null) {
            try {
                docId = UUID.fromString(meta.get("documentId").toString());
            } catch (Exception ignore) {

            }
        }
        Integer chunkIndex = null;
        if (meta.get("chunkIndex") instanceof Number n) {
            chunkIndex = n.intValue();
        }

        Integer pageNumber = null;
        if (meta.get("pageNumber") instanceof Number n) {
            pageNumber = n.intValue();
        } else if (meta.get("page_number") instanceof Number n) {
            pageNumber = n.intValue();
        }

        Double score = null;
        if (meta.get("distance") instanceof Number n) {
            score = 1.0 - n.doubleValue();
        }
        return CitationDto.builder().documentId(docId).fileName((String) meta.getOrDefault("fileName", "Unknown")).chunkIndex(chunkIndex).pageNumber(pageNumber).snippet(document.getText()).similarityScore(score).metadata(meta).build();
    }

    //    this is very important document that fetches the similar result from vector db
    private List<Document> retrieveRelevantDocuments(
            @NotBlank(message = "Query cannot be empty") String query,
            UUID documentId,
            Integer topK,
            Double similaritySearch,
            User user,
            String guestSessionId
    ) {

        int effectiveTopK = (topK != null && topK > 0) ? topK : appProperties.getRag().getTopK();

        double effectiveSimilarity = (similaritySearch != null) ? similaritySearch : appProperties.getRag().getSimilarityThreshold();

        SearchRequest.Builder searchRequestBuilder = SearchRequest.builder().
                query(query).
                topK(effectiveTopK);

        if (effectiveSimilarity > 0.0) {
            searchRequestBuilder.similarityThreshold(effectiveSimilarity);
        }

        VectorStore targetVectorStore = vectorStore;
        if (GuestWorkspaceService.isGuest(user)) {
            targetVectorStore = guestWorkspaceService.vectorStore(guestSessionId);
            if (documentId != null) {
                guestWorkspaceService.requireDocument(guestSessionId, documentId);
            }
        }
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        if (GuestWorkspaceService.isGuest(user)) {
            if (documentId != null) {
                searchRequestBuilder.filterExpression(b.eq("documentId", documentId.toString()).build());
            }
        } else if (documentId != null) {
            searchRequestBuilder.filterExpression(
                    b.and(
                            b.eq("userId", user.getId().toString()),
                            b.eq("documentId", documentId.toString())
                    ).build()
            );
        } else {
            searchRequestBuilder.filterExpression(b.eq("userId", user.getId().toString()).build());
        }

        try {
            int estimatedQueryTokens = Math.max(
                    1,
                    (query.getBytes(StandardCharsets.UTF_8).length + 2) / 3
            );
            embeddingQuotaLimiter.acquireQueryTokens(estimatedQueryTokens);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for embedding quota.", e);
        }

        try {
            List<Document> documents = targetVectorStore.similaritySearch(searchRequestBuilder.build());
            log.info("Retrieved {} chunks for query: '{}' (scoped docId: {})", documents.size(), query, documentId);
            return documents;
        } catch (Exception e) {
            log.error("Similarity search failed for query: '{}'", query, e);
            throw new DocumentProcessingException("Failed to retrieve relevant document embeddings.", e);
        }


    }


}
