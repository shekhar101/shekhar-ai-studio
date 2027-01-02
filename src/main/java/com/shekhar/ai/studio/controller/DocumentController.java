package com.shekhar.ai.studio.controller;


import com.shekhar.ai.studio.dto.ApiResponse;
import com.shekhar.ai.studio.dto.DocumentMetadataDto;
import com.shekhar.ai.studio.dto.DocumentResponseDto;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.service.DocumentMetadataService;
import com.shekhar.ai.studio.service.GuestWorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController()
@RequestMapping("/api/v1/documents")
@Tag(
        name = "Document Management",
        description = "Endpoints for uploading, listing and managing documents and their vectors embeddings."
)
@RequiredArgsConstructor
public class DocumentController {

    private static final long MAX_DOCUMENT_SIZE_BYTES = 1024L * 1024L;

    private final DocumentMetadataService documentService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload and index a document(PDF, DOCX, TEXT, MD, CSV)",
            description = "This api is used to upload and index documents files."

    )
    public ResponseEntity<ApiResponse<DocumentResponseDto>> uploadDocument(
            @RequestParam("file") MultipartFile file,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId

    ) {

        validateDocumentSize(file);
        log.info("document uploading started:");
        User user = (User) authentication.getPrincipal();
//        System.out.println(user.getUsername());
//        System.out.println(user.getEmail());
//        System.out.println(user.getId());
//



//        process the files
        DocumentResponseDto documentResponseDto = this.documentService.uploadAndProcess(file,user,guestSessionId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.<DocumentResponseDto>builder()
                        .success(true)
                        .data(documentResponseDto)
                        .timestamp(LocalDateTime.now())
                        .message("Documents uploaded and indexed successfully")
                        .build());
    }


    // Accept one file for clients using the legacy batch endpoint.
    @PostMapping(value = "/upload-multiple", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload and index one document",
            description = "This endpoint accepts exactly one document up to 1 MB."
    )
    public ResponseEntity<ApiResponse<List<DocumentResponseDto>>> uploadMultiple(
            @RequestParam("files")
            List<MultipartFile> files,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {

        if (files.size() != 1) {
            throw new IllegalArgumentException("Upload exactly one file at a time.");
        }
        validateDocumentSize(files.get(0));
        User user=(User)authentication.getPrincipal();
        List<DocumentResponseDto> responseDtos = documentService.uploadMultipleDocuments(files,user,guestSessionId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        ApiResponse.<List<DocumentResponseDto>>
                                        builder()
                                .message("Document uploaded successfully")
                                .success(true)
                                .timestamp(LocalDateTime.now())
                                .data(responseDtos)
                                .build()
                );
    }

    private void validateDocumentSize(MultipartFile file) {
        if (file.getSize() > MAX_DOCUMENT_SIZE_BYTES) {
            throw new IllegalArgumentException("Document size must be 1 MB or smaller.");
        }
    }




    //    list all uploaded documents of logged in user
    @GetMapping("/user")
    @Operation(summary = "List all uploaded documents and their indexing status of the logged user")
    public ResponseEntity<ApiResponse<List<DocumentMetadataDto>>> getAllDocumentOfLoggedInUser(
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ){
        User user=(User)authentication.getPrincipal();
        java.util.List<DocumentMetadataDto> documents =documentService.getAllDocumentsByUser(user,guestSessionId);
        return ResponseEntity.ok(
                ApiResponse.<List<DocumentMetadataDto>>
                                builder()
                        .message("All documents is here")
                        .success(true)
                        .timestamp(LocalDateTime.now())
                        .data(documents)
                        .build()
        );
    }


    //    list all uploaded documents
//    Method for admin
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    @Operation(summary = "List all uploaded documents and their indexing status")
    public ResponseEntity<ApiResponse<List<DocumentMetadataDto>>> getAllDocuments(){
        java.util.List<DocumentMetadataDto> documents =documentService.getAllDocuments();
        return ResponseEntity.ok(
                ApiResponse.<List<DocumentMetadataDto>>
                                builder()
                        .message("All documents is here")
                        .success(true)
                        .timestamp(LocalDateTime.now())
                        .data(documents)
                        .build()
        );
    }


    @GetMapping("/{id}")
    @Operation(summary = "Get metadata of a specific document by ID")
    public ResponseEntity<ApiResponse<DocumentMetadataDto>> getDocumentById(
            @PathVariable UUID id,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        DocumentMetadataDto document = documentService.getDocumentById(id, user, guestSessionId);
        return ResponseEntity.ok(
                ApiResponse.<DocumentMetadataDto>
                                builder()
                        .message("Single document is here")
                        .success(true)
                        .timestamp(LocalDateTime.now())
                        .data(document)
                        .build()
        );
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a document and purge its vector embeddings from vector store")
    public ResponseEntity<ApiResponse<Void>> deleteDocument(
            @PathVariable UUID id,
            Authentication authentication,
            @RequestHeader(name = GuestWorkspaceService.SESSION_HEADER, required = false) String guestSessionId
    ) {
        User user = (User) authentication.getPrincipal();
        documentService.deleteDocument(id, user, guestSessionId);
        return ResponseEntity.ok(
                ApiResponse.<Void>
                                builder()
                        .message("Document deleted successfully")
                        .success(true)
                        .timestamp(LocalDateTime.now())
                        .data(null)
                        .build()
        );
    }

}
