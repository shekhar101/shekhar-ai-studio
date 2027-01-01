package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.DuplicateDocumentException;
import com.shekhar.ai.studio.exception.ResourceNotFoundException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentMetadataServiceTest {

    @Test
    void rejectsPreviouslyUploadedContentBeforeParsing() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentParserService parser = mock(DocumentParserService.class);
        DocumentIngestionService ingestion = mock(DocumentIngestionService.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, parser, ingestion, mock(ModelMapper.class), mock(JdbcTemplate.class),
                mock(GuestWorkspaceService.class));
        User user = User.builder().id(42L).build();
        MockMultipartFile file = new MockMultipartFile(
                "file", "renamed.txt", "text/plain", "same content".getBytes(StandardCharsets.UTF_8));

        when(repository.existsByUser_IdAndContentHash(eq(42L), any())).thenReturn(true);

        assertThrows(DuplicateDocumentException.class, () -> service.uploadAndProcess(file, user, null));

        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(parser, ingestion);
    }

    @Test
    void refusesToReadAnotherUsersDocument() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, mock(DocumentParserService.class), mock(DocumentIngestionService.class),
                mock(ModelMapper.class), mock(JdbcTemplate.class), mock(GuestWorkspaceService.class));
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
                repository, mock(DocumentParserService.class), mock(DocumentIngestionService.class),
                mock(ModelMapper.class), jdbcTemplate, mock(GuestWorkspaceService.class));
        User user = User.builder().id(42L).build();
        UUID documentId = UUID.randomUUID();

        when(repository.findByIdAndUser(documentId, user)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.deleteDocument(documentId, user, null));
        verify(repository, never()).delete(any());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void uploadsGuestDocumentsWithoutWritingToDatabase() {
        DocumentMetadataRepo repository = mock(DocumentMetadataRepo.class);
        DocumentParserService parser = mock(DocumentParserService.class);
        DocumentIngestionService ingestion = mock(DocumentIngestionService.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        GuestWorkspaceService guestWorkspace = mock(GuestWorkspaceService.class);
        DocumentMetadataService service = new DocumentMetadataService(
                repository, parser, ingestion, mock(ModelMapper.class), jdbcTemplate, guestWorkspace);
        User guest = User.builder().guest(true).build();
        String sessionId = UUID.randomUUID().toString();
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "guest-only content".getBytes(StandardCharsets.UTF_8));
        VectorStore sessionVectorStore = mock(VectorStore.class);

        when(guestWorkspace.hasDocumentContent(eq(sessionId), any())).thenReturn(false);
        when(guestWorkspace.vectorStore(sessionId)).thenReturn(sessionVectorStore);
        when(parser.parse(file)).thenReturn(List.of(new Document("guest-only content")));
        when(ingestion.ingestForGuest(any(), any(), eq(sessionVectorStore))).thenReturn(List.of("chunk-id"));

        service.uploadAndProcess(file, guest, sessionId);

        verify(guestWorkspace).addDocument(eq(sessionId), any(), eq(List.of("chunk-id")));
        verifyNoInteractions(repository, jdbcTemplate);
    }
}
