package com.shekhar.ai.studio.service;


import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.dto.*;
import com.shekhar.ai.studio.entity.Conversation;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.ConversationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.LocalDateTime;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RagService {
    private static final Logger log = LoggerFactory.getLogger(RagService.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final VectorStore vectorStore;
    private final AppProperties appProperties;
    private final ChatClient chatClient;

    private final ConversationRepository conversationRepository;
    private final WebSearchService webSearchService;
    private final GuestWorkspaceService guestWorkspaceService;


    //to ask any thing related to document
    public ChatResponseDto askQuestion(ChatRequestDto request, User user, String guestSessionId) {

        long startTime = System.currentTimeMillis();


        String conversationId = request.getConversationId() != null ? request.getConversationId() : UUID.randomUUID().toString();

        ensureConversationExists(conversationId, user, request.getQuestion(), guestSessionId);

        log.info("Processing query: '{}', scoped documentId: {}", request.getQuestion(), request.getDocumentId());


        List<Document> similarDocuments = this.retrieveRelevantDocuments(
                request.getQuestion(),
                request.getDocumentId(),
                request.getTopK(),
                request.getMinSimilarity(),
                user,
                guestSessionId
        );


        List<CitationDto> citationDtos = similarDocuments.stream().map(this::mapToCitation).toList();

        List<WebSearchResultDto> webResults = Boolean.TRUE.equals(request.getWebSearch())
                ? webSearchService.search(request.getQuestion(), request.getWebSearchMaxResults())
                : Collections.emptyList();

        String contextText = buildCombinedContext(buildContextString(similarDocuments), webResults);
        List<CitationDto> webCitationDtos = webResults.stream().map(this::mapToWebCitation).toList();

//        String prompt = buildPrompt(request.getQuestion(), contextText);

        //you have to use conversationId to remember the conversation
        //ChatMemory
        //ChatMemoryRepository
        String answer = this.chatClient
                .prompt()
                .system(s -> s.param("doc_context", contextText)
                        .param("current_date", currentDate(request.getTimeZone())))
                .user(request.getQuestion())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID,
                        memoryConversationId(user, guestSessionId, conversationId)))
                .call().content();
        long responseTime = System.currentTimeMillis() - startTime;
        log.info("Completed Q&A in {} ms with {} citations", responseTime, citationDtos.size());
        return ChatResponseDto.builder()
                .answer(answer)
                .conversationId(conversationId)
                .citations(citationDtos)
                .webCitations(webCitationDtos)
                .responseTimeMs(responseTime)
                .build();


    }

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

        if (conversationRepository.findByIdAndUser(conversationId, user).isPresent()) {
            return;
        }
        if (conversationRepository.existsByIdAndUserNot(conversationId, user)) {
            throw new ResourceNotFoundException("Conversation not found");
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
    public Flux<ServerSentEvent<String>> streamQuestionAnswer(
            ChatRequestDto requestDto,
            User user,
            String guestSessionId
    ) {
        log.info("Streaming query: '{}'", requestDto.getQuestion());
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
        List<WebSearchResultDto> webResults = Boolean.TRUE.equals(requestDto.getWebSearch())
                ? webSearchService.search(requestDto.getQuestion(), requestDto.getWebSearchMaxResults())
                : Collections.emptyList();
        String contextText = buildCombinedContext(buildContextString(relevantDocuments), webResults);
        List<CitationDto> webCitations = webResults.stream().map(this::mapToWebCitation).toList();
//        String userPrompt = buildPrompt(requestDto.getQuestion(), contextText);
        return chatClient.prompt()
                .system(s -> s.param("doc_context", contextText)
                        .param("current_date", currentDate(requestDto.getTimeZone())))
                .user(requestDto.getQuestion())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID,
                        memoryConversationId(user, guestSessionId, conversationId)))
                .stream()
                .content()
                .map(token -> ServerSentEvent.builder(token).build())
                .concatWith(Flux.defer(() -> {
                    List<ServerSentEvent<String>> events = new java.util.ArrayList<>();
                    if (!webCitations.isEmpty()) {
                        events.add(ServerSentEvent.builder(serializeWebCitations(webCitations)).event("sources").build());
                    }
                    events.add(ServerSentEvent.builder("[DONE]").build());
                    return Flux.fromIterable(events);
                }))
                .onErrorResume(error -> {
                    log.error("Answer stream failed for conversation '{}'", conversationId, error);
                    return Flux.just(
                            ServerSentEvent.builder("Answer stream failed. Check backend logs.")
                                    .event("error")
                                    .build(),
                            ServerSentEvent.builder("[DONE]").build()
                    );
                });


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

    private String buildCombinedContext(String documentContext, List<WebSearchResultDto> webResults) {
        StringBuilder context = new StringBuilder();
        if (documentContext != null && !documentContext.isBlank()) {
            context.append("Document Context:\n").append(documentContext);
        }
        if (webResults != null && !webResults.isEmpty()) {
            if (!context.isEmpty()) {
                context.append("\n\n");
            }
            context.append("Web Search Context:\n");
            for (WebSearchResultDto result : webResults) {
                context.append("[Web Source: ")
                        .append(result.getTitle())
                        .append(" | ")
                        .append(result.getUrl())
                        .append("]\n")
                        .append(result.getContent())
                        .append("\n\n");
            }
            context.append("When using web search context, cite relevant sources with their URL as a Markdown link.");
        }
        return context.toString();
    }

    private CitationDto mapToWebCitation(WebSearchResultDto result) {
        return CitationDto.builder()
                .fileName(result.getTitle())
                .snippet(result.getContent())
                .similarityScore(result.getScore())
                .metadata(Map.of(
                        "url", result.getUrl(),
                        "sourceType", "web"
                ))
                .build();
    }

    private String serializeWebCitations(List<CitationDto> citations) {
        try {
            return OBJECT_MAPPER.writeValueAsString(citations);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize web search sources", e);
        }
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
            List<Document> documents = targetVectorStore.similaritySearch(searchRequestBuilder.build());
            log.info("Retrieved {} chunks for query: '{}' (scoped docId: {})", documents.size(), query, documentId);
            return documents;
        } catch (Exception e) {
            log.error("Similarity search failed for query: '{}'", query, e);
            return Collections.emptyList();
        }


    }


}
