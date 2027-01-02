package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

class DocumentIngestionServiceTest {

    @Test
    void indexesChunksInQuotaBoundedBatchesAndReportsProgress() throws InterruptedException {
        AppProperties properties = new AppProperties();
        properties.getRag().setChunkSize(100);
        properties.getRag().setMinChunkSizeChars(1);
        properties.getRag().setMinChunkLengthToEmbed(1);
        properties.getRag().setEmbeddingTokensPerMinute(200);
        properties.getRag().setEmbeddingUploadTokensPerMinute(200);
        properties.getRag().setEmbeddingBatchSize(2);

        VectorStore vectorStore = mock(VectorStore.class);
        EmbeddingQuotaLimiter quotaLimiter = mock(EmbeddingQuotaLimiter.class);
        List<Integer> batchSizes = new ArrayList<>();
        doAnswer(invocation -> {
            List<Document> documents = invocation.getArgument(0);
            batchSizes.add(documents.size());
            return null;
        }).when(vectorStore).add(anyList());

        DocumentIngestionService service = new DocumentIngestionService(
                vectorStore,
                mock(DocumentMetadataRepo.class),
                properties,
                quotaLimiter
        );
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .filename("notes.txt")
                .contentType("text/plain")
                .status(DocumentStatus.UPLOADING)
                .build();

        service.ingest(metadata, List.of(new Document("token ".repeat(2_000))));

        assertFalse(batchSizes.isEmpty());
        assertEquals(DocumentStatus.INDEXED, metadata.getStatus());
        assertEquals(100, metadata.getProgress());
        assertTrue(batchSizes.stream().allMatch(size -> size <= 2));
        verify(quotaLimiter, times(batchSizes.size()))
                .acquireDocumentTokens(intThat(tokens -> tokens > 0 && tokens <= 200));
    }

    @Test
    void resumesAfterTheLastPersistedChunkCheckpoint() {
        AppProperties properties = new AppProperties();
        properties.getRag().setChunkSize(100);
        properties.getRag().setMinChunkSizeChars(1);
        properties.getRag().setMinChunkLengthToEmbed(1);
        properties.getRag().setEmbeddingTokensPerMinute(200);
        properties.getRag().setEmbeddingUploadTokensPerMinute(200);
        properties.getRag().setEmbeddingBatchSize(2);

        VectorStore vectorStore = mock(VectorStore.class);
        EmbeddingQuotaLimiter quotaLimiter = mock(EmbeddingQuotaLimiter.class);
        List<Integer> checkpoints = new ArrayList<>();
        List<Document> indexedChunks = new ArrayList<>();
        doAnswer(invocation -> {
            List<Document> documents = invocation.getArgument(0);
            indexedChunks.addAll(documents);
            return null;
        }).when(vectorStore).add(anyList());

        DocumentIngestionService service = new DocumentIngestionService(
                vectorStore,
                mock(DocumentMetadataRepo.class),
                properties,
                quotaLimiter
        );
        UUID documentId = UUID.randomUUID();
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(documentId)
                .filename("notes.txt")
                .contentType("text/plain")
                .status(DocumentStatus.PROCESSING)
                .progress(40)
                .build();

        int totalChunks = service.ingestResumable(
                metadata,
                List.of(new Document("token ".repeat(2_000))),
                10,
                checkpoints::add
        );

        assertTrue(totalChunks > 10);
        assertEquals(
                UUID.nameUUIDFromBytes((documentId + ":10").getBytes(StandardCharsets.UTF_8)).toString(),
                indexedChunks.get(0).getId()
        );
        assertTrue(checkpoints.stream().allMatch(checkpoint -> checkpoint > 10));
        assertEquals(totalChunks, checkpoints.get(checkpoints.size() - 1));
    }

    @Test
    void removesPartialVectorChunksWhenIndexingIsCancelled() {
        AppProperties properties = new AppProperties();
        properties.getRag().setChunkSize(100);
        properties.getRag().setMinChunkSizeChars(1);
        properties.getRag().setMinChunkLengthToEmbed(1);
        properties.getRag().setEmbeddingTokensPerMinute(200);
        properties.getRag().setEmbeddingUploadTokensPerMinute(200);
        properties.getRag().setEmbeddingBatchSize(2);

        VectorStore vectorStore = mock(VectorStore.class);
        EmbeddingQuotaLimiter quotaLimiter = mock(EmbeddingQuotaLimiter.class);
        AtomicBoolean batchWritten = new AtomicBoolean();
        doAnswer(invocation -> {
            batchWritten.set(true);
            return null;
        }).when(vectorStore).add(anyList());

        DocumentIngestionService service = new DocumentIngestionService(
                vectorStore,
                mock(DocumentMetadataRepo.class),
                properties,
                quotaLimiter
        );
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(UUID.randomUUID())
                .filename("notes.txt")
                .contentType("text/plain")
                .status(DocumentStatus.PROCESSING)
                .build();

        assertThrows(CancellationException.class, () -> service.ingestResumable(
                metadata,
                List.of(new Document("token ".repeat(2_000))),
                0,
                ignored -> {},
                batchWritten::get
        ));

        assertEquals(DocumentStatus.PROCESSING, metadata.getStatus());
        verify(vectorStore).delete(anyList());
    }
}
