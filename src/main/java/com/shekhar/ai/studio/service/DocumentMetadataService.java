package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.DocumentMetadataDto;
import com.shekhar.ai.studio.dto.DocumentResponseDto;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.DuplicateDocumentException;
import com.shekhar.ai.studio.exception.DocumentProcessingException;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentMetadataService {

    private static final String CONTENT_HASH_UNIQUE_CONSTRAINT = "uk_document_metadata_user_content_hash";
    private static final Logger log = LoggerFactory.getLogger(DocumentMetadataService.class);

    private final DocumentMetadataRepo documentMetadataRepo;
    private final DocumentParserService parserService;
    private final DocumentIngestionService ingestionService;
    private final ModelMapper modelMapper;
    private final JdbcTemplate jdbcTemplate;
    private final GuestWorkspaceService guestWorkspaceService;


    //method to upload and parse document
    @Transactional
    public DocumentResponseDto uploadAndProcess(MultipartFile file, User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            return uploadForGuest(file, user, guestSessionId);
        }

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String contentType = file.getContentType() != null ? file.getContentType() : "application/octat-stream";
        String contentHash = calculateContentHash(file);

        if (documentMetadataRepo.existsByUser_IdAndContentHash(user.getId(), contentHash)) {
            throw new DuplicateDocumentException("This document has already been uploaded.");
        }

        //document meta data create
        //storing the user detail with document metadata
        DocumentMetadata documentMetadata = DocumentMetadata
                .builder()
                .filename(fileName)
                .contentType(contentType)
                .contentHash(contentHash)
                .status(DocumentStatus.UPLOADING)
                .fileSize(file.getSize())
                .createdAt(LocalDateTime.now())
                .user(user)
                .build();


        try {
            documentMetadata = documentMetadataRepo.saveAndFlush(documentMetadata);
        } catch (DataIntegrityViolationException e) {
            if (isDuplicateContentConstraint(e)) {
                throw new DuplicateDocumentException("This document has already been uploaded.");
            }
            throw e;
        }
        List<Document> parsedDocs = null;
        int chunksCreated = 0;

        try {
            //parse the file
            parsedDocs = parserService.parse(file);

            //ingest service
            chunksCreated = ingestionService.ingest(documentMetadata, parsedDocs);
        } catch (
                DocumentProcessingException e
        ) {
            log.info("Document metadata deleting due to fail processing");
            documentMetadataRepo.delete(documentMetadata);
            throw e;
        }


        //documentMetadata.setTotalChunks(chunksCreated);
        //save the document metadata


        return DocumentResponseDto.builder()
                .id(documentMetadata.getId())
                .fileName(documentMetadata.getFilename())
                .fileSize(documentMetadata.getFileSize())
                .chunksCreated(chunksCreated)
                .status(documentMetadata.getStatus())
                .message("Document successfully processed and indexed.")
                .userId(user.getId())
                .build();


    }

    private String calculateContentHash(MultipartFile file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes()));
        } catch (IOException e) {
            throw new DocumentProcessingException("Could not read uploaded file for duplicate check.", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    private boolean isDuplicateContentConstraint(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && CONTENT_HASH_UNIQUE_CONSTRAINT.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    private DocumentResponseDto uploadForGuest(MultipartFile file, User user, String guestSessionId) {
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        String contentHash = calculateContentHash(file);
        if (guestWorkspaceService.hasDocumentContent(guestSessionId, contentHash)) {
            throw new DuplicateDocumentException("This document has already been uploaded.");
        }

        LocalDateTime now = LocalDateTime.now();
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .filename(fileName)
                .contentType(contentType)
                .contentHash(contentHash)
                .fileSize(file.getSize())
                .status(DocumentStatus.UPLOADING)
                .createdAt(now)
                .updatedAt(now)
                .build();

        List<Document> parsedDocs = parserService.parse(file);
        List<String> vectorIds = ingestionService.ingestForGuest(
                metadata, parsedDocs, guestWorkspaceService.vectorStore(guestSessionId));
        metadata.setUpdatedAt(LocalDateTime.now());
        guestWorkspaceService.addDocument(guestSessionId, metadata, vectorIds);

        return DocumentResponseDto.builder()
                .id(metadata.getId())
                .fileName(metadata.getFilename())
                .fileSize(metadata.getFileSize())
                .chunksCreated(vectorIds.size())
                .status(metadata.getStatus())
                .message("Document successfully processed and indexed.")
                .build();
    }

    public List<DocumentResponseDto> uploadMultipleDocuments(
            List<MultipartFile> files,
            User user,
            String guestSessionId
    ) {


        List<DocumentResponseDto> responseDtos = new ArrayList<>();

        for (MultipartFile file : files) {
            DocumentResponseDto result = this.uploadAndProcess(file, user, guestSessionId);
            responseDtos.add(result);
        }

        return responseDtos;


    }


    //    to get all the documents: This method is useful for admin
    public List<DocumentMetadataDto> getAllDocuments() {

        List<DocumentMetadata> allDocuments = documentMetadataRepo.findAllByOrderByCreatedAtDesc();
        return allDocuments.stream()
                .map(documentMetadata -> modelMapper.map(documentMetadata, DocumentMetadataDto.class))
                .toList();

    }

    public List<DocumentMetadataDto> getAllDocumentsByUser(User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            return guestWorkspaceService.listDocuments(guestSessionId).stream()
                    .map(document -> modelMapper.map(document, DocumentMetadataDto.class))
                    .toList();
        }
        List<DocumentMetadata> documents = documentMetadataRepo.findByUserOrderByCreatedAtDesc(user);
        return documents.stream()
                .map(documentMetadata -> modelMapper.map(documentMetadata, DocumentMetadataDto.class))
                .toList();
    }

    public DocumentMetadataDto getDocumentById(UUID id, User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            DocumentMetadata document = guestWorkspaceService.requireDocument(guestSessionId, id);
            return modelMapper.map(document, DocumentMetadataDto.class);
        }
        DocumentMetadata documentMetadata = documentMetadataRepo.findByIdAndUser(id, user)
                .orElseThrow(() -> new ResourceNotFoundException("Document with given id not found !!"));
        return modelMapper.map(documentMetadata, DocumentMetadataDto.class);


    }

    @Transactional
    public void deleteDocument(UUID id, User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            guestWorkspaceService.deleteDocument(guestSessionId, id);
            return;
        }
        DocumentMetadata documentMetadata = documentMetadataRepo.findByIdAndUser(id, user)
                .orElseThrow(() -> new ResourceNotFoundException("Document with given id not found !!"));


        documentMetadataRepo.delete(documentMetadata);
        //delete the vector entries
        try {
            String deleteVectorsSql = "DELETE FROM vector_store WHERE metadata->>'documentId' = ?";
            int deletedCount = jdbcTemplate.update(deleteVectorsSql, id.toString());
            log.info("Deleted {} vector chunks for document id {} ", deletedCount, id);

        } catch (Exception e) {
            log.warn("cloud not delete vectors from vector store directly: {}", e.getMessage());
        }

    }
}
