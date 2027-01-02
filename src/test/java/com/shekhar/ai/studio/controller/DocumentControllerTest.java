package com.shekhar.ai.studio.controller;

import com.shekhar.ai.studio.service.DocumentMetadataService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DocumentControllerTest {

    private final DocumentMetadataService documentService = mock(DocumentMetadataService.class);
    private final DocumentController controller = new DocumentController(documentService);

    @Test
    void rejectsSingleUploadsLargerThanOneMegabyte() {
        MultipartFile file = new MockMultipartFile(
                "file", "large.txt", "text/plain", new byte[1024 * 1024 + 1]);

        assertThrows(IllegalArgumentException.class, () -> controller.uploadDocument(file, null, null));
        verifyNoInteractions(documentService);
    }

    @Test
    void rejectsMultipleFilesOnBatchEndpoint() {
        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "one.txt", "text/plain", new byte[1]),
                new MockMultipartFile("files", "two.txt", "text/plain", new byte[1]));

        assertThrows(IllegalArgumentException.class, () -> controller.uploadMultiple(files, null, null));
        verifyNoInteractions(documentService);
    }
}
