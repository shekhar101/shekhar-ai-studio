package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.service.DocumentMetadataService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DocumentControllerTest {

    private final DocumentMetadataService documentService = mock(DocumentMetadataService.class);
    private final DocumentController controller = new DocumentController(documentService);

    @Test
    void rejectsSingleUploadsLargerThanFiveMegabytes() {
        MultipartFile file = new MockMultipartFile(
                "file", "large.txt", "text/plain", new byte[5 * 1024 * 1024 + 1]);

        assertThrows(IllegalArgumentException.class, () -> controller.uploadDocument(file, null, null));
        verifyNoInteractions(documentService);
    }

    @Test
    void acceptsSingleUploadsOfFiveMegabytes() {
        MultipartFile file = new MockMultipartFile(
                "file", "large.txt", "text/plain", new byte[5 * 1024 * 1024]);

        var response = controller.uploadDocument(file, mock(Authentication.class), null);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        verify(documentService).uploadAndProcess(file, null, null);
    }

    @Test
    void rejectsMultipleFilesOnBatchEndpoint() {
        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "one.txt", "text/plain", new byte[1]),
                new MockMultipartFile("files", "two.txt", "text/plain", new byte[1]));

        assertThrows(IllegalArgumentException.class, () -> controller.uploadMultiple(files, null, null));
        verifyNoInteractions(documentService);
    }

    @Test
    void cancelsDocumentIndexing() {
        UUID documentId = UUID.randomUUID();

        var response = controller.cancelDocument(documentId, mock(Authentication.class), null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(documentService).cancelDocument(documentId, null, null);
    }
}
