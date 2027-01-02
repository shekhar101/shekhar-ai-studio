package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.dto.DocumentMetadataDto;
import com.shekhar.ai.studio.dto.DocumentResponseDto;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.DuplicateDocumentException;
import com.shekhar.ai.studio.exception.DocumentProcessingException;
import com.shekhar.ai.studio.exception.DocumentProcessingQueueFullException;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private final ModelMapper modelMapper;
    private final JdbcTemplate jdbcTemplate;
    private final GuestWorkspaceService guestWorkspaceService;
    private final DocumentProcessingService documentProcessingService;


    //method to upload and parse document
    public DocumentResponseDto uploadAndProcess(MultipartFile file, User user, String guestSessionId) {
        byte[] fileBytes = readFile(file);
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document";
        String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        String contentHash = calculateContentHash(fileBytes);

        if (GuestWorkspaceService.isGuest(user)) {
            return uploadForGuest(file, user, guestSessionId, fileBytes, fileName, contentType, contentHash);
        }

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
                .progress(0)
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
        try {
            documentProcessingService.enqueueUserDocument(documentMetadata.getId(), fileBytes);
        } catch (DocumentProcessingQueueFullException e) {
            documentMetadataRepo.delete(documentMetadata);
            throw e;
        } catch (RuntimeException e) {
            documentMetadataRepo.delete(documentMetadata);
            throw e;
        }

        return queuedResponse(documentMetadata, user);
    }

    private byte[] readFile(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new DocumentProcessingException("Could not read uploaded file for duplicate check.", e);
        }
    }

    private String calculateContentHash(byte[] fileBytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fileBytes));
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

    private DocumentResponseDto uploadForGuest(
            MultipartFile file,
            User user,
            String guestSessionId,
            byte[] fileBytes,
            String fileName,
            String contentType,
            String contentHash
    ) {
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
                .progress(0)
                .createdAt(now)
                .updatedAt(now)
                .build();

        guestWorkspaceService.addDocument(guestSessionId, metadata, List.of());
        try {
            documentProcessingService.enqueueGuestDocument(
                    guestSessionId, metadata.getId(), fileBytes, fileName, contentType
            );
        } catch (DocumentProcessingQueueFullException e) {
            guestWorkspaceService.deleteDocument(guestSessionId, metadata.getId());
            throw e;
        }
        return queuedResponse(metadata, user);
    }

    private DocumentResponseDto queuedResponse(DocumentMetadata metadata, User user) {
        return DocumentResponseDto.builder()
                .id(metadata.getId())
                .fileName(metadata.getFilename())
                .fileSize(metadata.getFileSize())
                .chunksCreated(null)
                .status(metadata.getStatus())
                .message("Upload received. Document indexing is running in the background.")
                .userId(user == null ? null : user.getId())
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

    public void cancelDocument(UUID id, User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            DocumentMetadata metadata = guestWorkspaceService.requireDocument(guestSessionId, id);
            ensureProcessing(metadata);
            documentProcessingService.cancelDocument(id);
            metadata = guestWorkspaceService.requireDocument(guestSessionId, id);
            ensureCancellationCanComplete(metadata);
            markCancelled(metadata);
            guestWorkspaceService.addDocument(guestSessionId, metadata, List.of());
            return;
        }

        DocumentMetadata metadata = documentMetadataRepo.findByIdAndUser(id, user)
                .orElseThrow(() -> new ResourceNotFoundException("Document with given id not found !!"));
        ensureProcessing(metadata);
        documentProcessingService.cancelDocument(id);
        metadata = documentMetadataRepo.findByIdAndUser(id, user)
                .orElseThrow(() -> new ResourceNotFoundException("Document with given id not found !!"));
        ensureCancellationCanComplete(metadata);
        markCancelled(metadata);
        jdbcTemplate.update("DELETE FROM vector_store WHERE metadata->>'documentId' = ?", id.toString());
        documentMetadataRepo.save(metadata);
    }

    public void cancelGuestProcessingDocuments(User user, String guestSessionId) {
        if (!GuestWorkspaceService.isGuest(user)) {
            throw new IllegalArgumentException("This operation is only available for guest sessions.");
        }

        List<DocumentMetadata> documents = guestWorkspaceService.listDocuments(guestSessionId);
        for (DocumentMetadata document : documents) {
            if (document.getStatus() != DocumentStatus.UPLOADING
                    && document.getStatus() != DocumentStatus.PROCESSING) {
                continue;
            }

            documentProcessingService.cancelDocument(document.getId());
            DocumentMetadata latest = guestWorkspaceService.requireDocument(guestSessionId, document.getId());
            if (latest.getStatus() == DocumentStatus.UPLOADING || latest.getStatus() == DocumentStatus.PROCESSING) {
                markCancelled(latest);
                guestWorkspaceService.addDocument(guestSessionId, latest, List.of());
            }
        }
    }

    @Transactional
    public void deleteDocument(UUID id, User user, String guestSessionId) {
        if (GuestWorkspaceService.isGuest(user)) {
            DocumentMetadata document = guestWorkspaceService.requireDocument(guestSessionId, id);
            ensureNotProcessing(document);
            guestWorkspaceService.deleteDocument(guestSessionId, id);
            return;
        }
        DocumentMetadata documentMetadata = documentMetadataRepo.findByIdAndUser(id, user)
                .orElseThrow(() -> new ResourceNotFoundException("Document with given id not found !!"));
        ensureNotProcessing(documentMetadata);

        documentProcessingService.removeUserJob(id);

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

    private void ensureNotProcessing(DocumentMetadata metadata) {
        if (metadata.getStatus() == DocumentStatus.UPLOADING || metadata.getStatus() == DocumentStatus.PROCESSING) {
            throw new IllegalArgumentException("Wait for indexing to finish before deleting this document.");
        }
    }

    private void ensureProcessing(DocumentMetadata metadata) {
        if (metadata.getStatus() != DocumentStatus.UPLOADING && metadata.getStatus() != DocumentStatus.PROCESSING) {
            throw new IllegalArgumentException("Document indexing is no longer in progress.");
        }
    }

    private void ensureCancellationCanComplete(DocumentMetadata metadata) {
        if (metadata.getStatus() != DocumentStatus.UPLOADING && metadata.getStatus() != DocumentStatus.PROCESSING) {
            throw new IllegalArgumentException("Document indexing has already finished.");
        }
    }

    private void markCancelled(DocumentMetadata metadata) {
        metadata.setStatus(DocumentStatus.CANCELLED);
        metadata.setErrorMessage("Indexing cancelled by user.");
        metadata.setProgress(0);
        metadata.setUpdatedAt(LocalDateTime.now());
    }
}
