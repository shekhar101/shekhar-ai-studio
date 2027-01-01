package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.dto.*;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.service.GuestWorkspaceService;
import com.shekhar.ai.studio.service.RagService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/chat")
@Tag(
        name = "Chat Management",
        description = "All chat related apis goes here."
)
@RequiredArgsConstructor
public class ChatController {


    private final RagService ragService;


    @PostMapping(value = "/stream", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream real-time Q&A answer tokens via Server-Sent Events (SSE)")
    public Flux<ServerSentEvent<Object>> streamQuestion(
            @Valid @RequestBody ChatRequestDto requestDto,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ){
        User user= (User) authentication.getPrincipal();
        return ragService.streamQuestionAnswer(requestDto,user,guestSessionId);
    }

    @PostMapping(value = "/stream-images", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE, produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream a vision chat response for uploaded images")
    public Flux<ServerSentEvent<Object>> streamImages(
            @RequestParam("question") String question,
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(name = "conversationId", required = false) String conversationId,
            @RequestParam(name = "timeZone", required = false) String timeZone,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        return ragService.streamImageQuestionAnswer(question, files, conversationId, timeZone, user, guestSessionId);
    }


    @PostMapping("/search/similarity")
    @Operation(summary = "Perform semantic similarity search on stored document vectors")
    public ResponseEntity<ApiResponse<SearchResultDto>> searchSimilar(
            @Valid @RequestBody SearchRequestDto request,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId

    ) {

        User user= (User) authentication.getPrincipal();
        SearchResultDto results = ragService.searchSimilarChunks(request,user,guestSessionId);
        return ResponseEntity.ok(
                ApiResponse.
                        <SearchResultDto>
                        builder()
                        .success(true)
                        .message(null)
                        .data(results)
                        .timestamp(LocalDateTime.now())
                        .build()
        );
    }

}
