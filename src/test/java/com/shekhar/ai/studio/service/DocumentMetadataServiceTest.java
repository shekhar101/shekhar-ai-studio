package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.exception.DuplicateDocumentException;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DocumentMetadataServiceTest {

    @Test
    void rejectsPreviouslyUploadedContentBeforeParsing() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentProcessingService processing = mock(DocumentProcessingService.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), mock(JdbcTemplate.class),
                mock(GuestWorkspaceService.class), processing);
        User user = User.builder().id(42L).build();
        MockMultipartFile file = new MockMultipartFile(
                "file", "renamed.txt", "text/plain", "same content".getBytes(StandardCharsets.UTF_8));

        when(repository.existsByUser_IdAndContentHash(eq(42L), any())).thenReturn(true);

        assertThrows(DuplicateDocumentException.class, () -> service.uploadAndProcess(file, user, null));

        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(processing);
    }

    @Test
    void queuesUserDocumentsForBackgroundIndexing() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentProcessingService processing = mock(DocumentProcessingService.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), mock(JdbcTemplate.class),
                mock(GuestWorkspaceService.class), processing);
        User user = User.builder().id(42L).build();
        byte[] content = "queued content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", content);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
            DocumentMetadata metadata = invocation.getArgument(0);
            metadata.setId(UUID.randomUUID());
            return metadata;
        });

        var response = service.uploadAndProcess(file, user, null);

        assertEquals("Upload received. Document indexing is running in the background.", response.getMessage());
        verify(processing).enqueueUserDocument(
                eq(response.getId()),
                argThat(bytes -> Arrays.equals(bytes, content))
        );
    }

    @Test
    void refusesToReadAnotherUsersDocument() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), mock(JdbcTemplate.class),
                mock(GuestWorkspaceService.class), mock(DocumentProcessingService.class));
        User user = User.builder().id(42L).build();
        UUID documentId = UUID.randomUUID();

        when(repository.findByIdAndUser(documentId, user)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.getDocumentById(documentId, user, null));
        verify(repository, never()).findById(documentId);
    }

    @Test
    void refusesToDeleteAnotherUsersDocument() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), jdbcTemplate,
                mock(GuestWorkspaceService.class), mock(DocumentProcessingService.class));
        User user = User.builder().id(42L).build();
        UUID documentId = UUID.randomUUID();

        when(repository.findByIdAndUser(documentId, user)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.deleteDocument(documentId, user, null));
        verify(repository, never()).delete(any());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void cancelsAnOwnedDocumentWhileItIsIndexing() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentProcessingService processing = mock(DocumentProcessingService.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .status(DocumentStatus.PROCESSING)
                .build();
        User user = User.builder().id(42L).build();
        when(repository.findByIdAndUser(metadata.getId(), user)).thenReturn(Optional.of(metadata));
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), jdbcTemplate,
                mock(GuestWorkspaceService.class), processing);

        service.cancelDocument(metadata.getId(), user, null);

        assertEquals(DocumentStatus.CANCELLED, metadata.getStatus());
        verify(processing).cancelDocument(metadata.getId());
        verify(repository).save(metadata);
    }

    @Test
    void cancelsGuestProcessingAndKeepsTheDocumentInMemory() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        GuestWorkspaceService guestWorkspace = mock(GuestWorkspaceService.class);
        DocumentProcessingService processing = mock(DocumentProcessingService.class);
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .status(DocumentStatus.PROCESSING)
                .build();
        User guest = User.builder().guest(true).build();
        String sessionId = UUID.randomUUID().toString();
        when(guestWorkspace.listDocuments(sessionId)).thenReturn(java.util.List.of(metadata));
        when(guestWorkspace.requireDocument(sessionId, metadata.getId())).thenReturn(metadata);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), mock(JdbcTemplate.class), guestWorkspace, processing);

        service.cancelGuestProcessingDocuments(guest, sessionId);

        assertEquals(DocumentStatus.CANCELLED, metadata.getStatus());
        verify(processing).cancelDocument(metadata.getId());
        verify(guestWorkspace).addDocument(sessionId, metadata, java.util.List.of());
        verifyNoInteractions(repository);
    }

    @Test
    void uploadsGuestDocumentsWithoutWritingToDatabase() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        GuestWorkspaceService guestWorkspace = mock(GuestWorkspaceService.class);
        DocumentProcessingService processing = mock(DocumentProcessingService.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(ModelMapper.class), jdbcTemplate, guestWorkspace, processing);
        User guest = User.builder().guest(true).build();
        String sessionId = UUID.randomUUID().toString();
        byte[] content = "guest-only content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", content);

        when(guestWorkspace.hasDocumentContent(eq(sessionId), any())).thenReturn(false);

        var response = service.uploadAndProcess(file, guest, sessionId);

        verify(guestWorkspace).addDocument(eq(sessionId), any(), eq(java.util.List.of()));
        verify(processing).enqueueGuestDocument(
                eq(sessionId),
                eq(response.getId()),
                argThat(bytes -> Arrays.equals(bytes, content)),
                eq("notes.txt"),
                eq("text/plain")
        );
        verifyNoInteractions(repository, jdbcTemplate);
    }
}
