package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentProcessingJob;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import com.shekhar.ai.studio.repository.DocumentProcessingJobRepo;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DocumentProcessingServiceTest {

    @Test
    void resumesQueuedDocumentsFromTheirPersistedChunkCheckpoint() {
        UUID documentId = UUID.randomUUID();
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(documentId)
                .filename("notes.txt")
                .contentType("text/plain")
                .status(DocumentStatus.PROCESSING)
                .progress(40)
                .build();
        DocumentProcessingJob job = DocumentProcessingJob.builder()
                .documentId(documentId)
                .sourceFile(new byte[]{1})
                .nextChunkIndex(4)
                .build();
        List<Document> parsedDocuments = List.of(new Document("document text"));
        DocumentMetadataRepo metadataRepo = mock(DocumentMetadataRepo.class);
        DocumentProcessingJobRepo jobRepo = mock(DocumentProcessingJobRepo.class);
        DocumentParserService parser = mock(DocumentParserService.class);
        DocumentIngestionService ingestion = mock(DocumentIngestionService.class);
        Executor directExecutor = Runnable::run;

        when(jobRepo.findAll()).thenReturn(List.of(job));
        when(metadataRepo.findByStatusIn(any())).thenReturn(List.of(metadata));
        when(metadataRepo.existsById(documentId)).thenReturn(true);
        when(metadataRepo.findById(documentId)).thenReturn(Optional.of(metadata));
        when(jobRepo.findById(documentId)).thenReturn(Optional.of(job));
        when(parser.parse(job.getSourceFile(), metadata.getFilename(), metadata.getContentType()))
                .thenReturn(parsedDocuments);
        doAnswer(invocation -> {
            int resumeFrom = invocation.getArgument(2);
            java.util.function.IntConsumer checkpoint = invocation.getArgument(3);
            assertEquals(4, resumeFrom);
            checkpoint.accept(7);
            metadata.setStatus(DocumentStatus.INDEXED);
            return 10;
        }).when(ingestion).ingestResumable(eq(metadata), eq(parsedDocuments), eq(4), any(), any());

        DocumentProcessingService service = new DocumentProcessingService(
                directExecutor, metadataRepo, jobRepo, parser, ingestion, mock(GuestWorkspaceService.class)
        );

        service.resumeInterruptedDocuments();

        assertEquals(7, job.getNextChunkIndex());
        verify(jobRepo).save(job);
        verify(jobRepo).delete(job);
    }

    @Test
    void cancelsQueuedDocumentsBeforeTheyStartProcessing() {
        UUID documentId = UUID.randomUUID();
        DocumentMetadataRepo metadataRepo = mock(DocumentMetadataRepo.class);
        DocumentProcessingJobRepo jobRepo = mock(DocumentProcessingJobRepo.class);
        DocumentParserService parser = mock(DocumentParserService.class);
        DocumentIngestionService ingestion = mock(DocumentIngestionService.class);
        AtomicReference<Runnable> queuedTask = new AtomicReference<>();

        DocumentProcessingService service = new DocumentProcessingService(
                queuedTask::set,
                metadataRepo,
                jobRepo,
                parser,
                ingestion,
                mock(GuestWorkspaceService.class)
        );

        service.enqueueUserDocument(documentId, new byte[]{1});
        service.cancelDocument(documentId);
        queuedTask.get().run();

        verify(jobRepo).deleteById(documentId);
        verifyNoInteractions(metadataRepo, parser, ingestion);
    }

    @Test
    void interruptsAnActiveDocumentParserWhenCancellationIsRequested() throws Exception {
        UUID documentId = UUID.randomUUID();
        DocumentMetadata metadata = DocumentMetadata.builder()
                .id(documentId)
                .filename("notes.txt")
                .contentType("text/plain")
                .status(DocumentStatus.UPLOADING)
                .progress(0)
                .build();
        DocumentProcessingJob job = DocumentProcessingJob.builder()
                .documentId(documentId)
                .sourceFile(new byte[]{1})
                .nextChunkIndex(0)
                .build();
        DocumentMetadataRepo metadataRepo = mock(DocumentMetadataRepo.class);
        DocumentProcessingJobRepo jobRepo = mock(DocumentProcessingJobRepo.class);
        DocumentParserService parser = mock(DocumentParserService.class);
        DocumentIngestionService ingestion = mock(DocumentIngestionService.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch parserStarted = new CountDownLatch(1);

        when(metadataRepo.findById(documentId)).thenReturn(Optional.of(metadata));
        when(jobRepo.findById(documentId)).thenReturn(Optional.of(job));
        doAnswer(invocation -> {
            parserStarted.countDown();
            new CountDownLatch(1).await();
            return List.of(new Document("text"));
        }).when(parser).parse(job.getSourceFile(), metadata.getFilename(), metadata.getContentType());

        try {
            DocumentProcessingService service = new DocumentProcessingService(
                    executor, metadataRepo, jobRepo, parser, ingestion, mock(GuestWorkspaceService.class)
            );
            service.enqueueUserDocument(documentId, new byte[]{1});

            assertTrue(parserStarted.await(5, TimeUnit.SECONDS));
            service.cancelDocument(documentId);

            verify(jobRepo).delete(job);
            verifyNoInteractions(ingestion);
        } finally {
            executor.shutdownNow();
        }
    }
}
