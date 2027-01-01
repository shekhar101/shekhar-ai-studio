package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.User;
import com.shekhar.ai.studio.exception.DuplicateDocumentException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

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
                repository, parser, ingestion, mock(ModelMapper.class), mock(JdbcTemplate.class));
        User user = User.builder().id(42L).build();
        MockMultipartFile file = new MockMultipartFile(
                "file", "renamed.txt", "text/plain", "same content".getBytes(StandardCharsets.UTF_8));

        when(repository.existsByUser_IdAndContentHash(eq(42L), any())).thenReturn(true);

        assertThrows(DuplicateDocumentException.class, () -> service.uploadAndProcess(file, user));

        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(parser, ingestion);
    }
}
