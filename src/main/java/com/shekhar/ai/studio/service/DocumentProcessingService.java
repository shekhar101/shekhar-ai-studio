package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentProcessingJob;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.exception.DocumentProcessingQueueFullException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import com.shekhar.ai.studio.repository.DocumentProcessingJobRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.ai.document.Document;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class DocumentProcessingService {

    @Qualifier("documentProcessingExecutor")
    private final Executor executor;
    private final DocumentMetadataRepo documentMetadataRepo;
    private final DocumentProcessingJobRepo documentProcessingJobRepo;
    private final DocumentParserService parserService;
    private final DocumentIngestionService ingestionService;
    private final GuestWorkspaceService guestWorkspaceService;
    private final ConcurrentHashMap<UUID, ProcessingTask> activeTasks = new ConcurrentHashMap<>();

    public DocumentProcessingService(
            @Qualifier("documentProcessingExecutor") Executor executor,
            DocumentMetadataRepo documentMetadataRepo,
            DocumentProcessingJobRepo documentProcessingJobRepo,
            DocumentParserService parserService,
            DocumentIngestionService ingestionService,
            GuestWorkspaceService guestWorkspaceService
    ) {
        this.executor = executor;
        this.documentMetadataRepo = documentMetadataRepo;
        this.documentProcessingJobRepo = documentProcessingJobRepo;
        this.parserService = parserService;
        this.ingestionService = ingestionService;
        this.guestWorkspaceService = guestWorkspaceService;
    }

    public void enqueueUserDocument(
            UUID documentId,
            byte[] fileBytes
    ) {
        documentProcessingJobRepo.saveAndFlush(DocumentProcessingJob.builder()
                .documentId(documentId)
                .sourceFile(fileBytes)
                .nextChunkIndex(0)
                .build());
        try {
            submit(documentId, () -> processUserDocument(documentId));
        } catch (DocumentProcessingQueueFullException error) {
            documentProcessingJobRepo.deleteById(documentId);
            throw error;
        }
    }

    public void enqueueGuestDocument(
            String guestSessionId,
            UUID documentId,
            byte[] fileBytes,
            String fileName,
            String contentType
    ) {
        submit(documentId, () -> processGuestDocument(guestSessionId, documentId, fileBytes, fileName, contentType));
    }

    public void removeUserJob(UUID documentId) {
        documentProcessingJobRepo.deleteById(documentId);
    }

    public void cancelDocument(UUID documentId) {
        ProcessingTask task = activeTasks.get(documentId);
        if (task != null) {
            task.cancelAndWait();
        }
        documentProcessingJobRepo.deleteById(documentId);
    }

    private void submit(UUID documentId, Runnable work) {
        ProcessingTask task = new ProcessingTask(documentId, work);
        if (activeTasks.putIfAbsent(documentId, task) != null) {
            throw new IllegalStateException("Document indexing is already running.");
        }
        try {
            executor.execute(task);
        } catch (TaskRejectedException error) {
            task.cancel(false);
            throw new DocumentProcessingQueueFullException(error);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void resumeInterruptedDocuments() {
        List<DocumentProcessingJob> pendingJobs = documentProcessingJobRepo.findAll();
        java.util.Set<UUID> resumableIds = pendingJobs.stream()
                .map(DocumentProcessingJob::getDocumentId)
                .collect(java.util.stream.Collectors.toSet());
        List<DocumentMetadata> interruptedDocuments = documentMetadataRepo.findByStatusIn(
                List.of(DocumentStatus.UPLOADING, DocumentStatus.PROCESSING)
        );
        for (DocumentMetadata metadata : interruptedDocuments) {
            if (!resumableIds.contains(metadata.getId())) {
                markFailed(metadata, new IllegalStateException(
                        "Indexing could not resume after a server restart. Please upload the document again."
                ));
                documentMetadataRepo.save(metadata);
            }
        }
        for (DocumentProcessingJob job : pendingJobs) {
            if (!documentMetadataRepo.existsById(job.getDocumentId())) {
                documentProcessingJobRepo.delete(job);
                continue;
            }
            try {
                submit(job.getDocumentId(), () -> processUserDocument(job.getDocumentId()));
            } catch (DocumentProcessingQueueFullException error) {
                log.error("Unable to restore queued document {} after startup", job.getDocumentId(), error);
                break;
            }
        }
    }

    private void processUserDocument(UUID documentId) {
        DocumentMetadata metadata = documentMetadataRepo.findById(documentId).orElse(null);
        DocumentProcessingJob job = documentProcessingJobRepo.findById(documentId).orElse(null);
        if (metadata == null || job == null) {
            log.warn("Queued document {} no longer exists", documentId);
            if (job != null) {
                documentProcessingJobRepo.delete(job);
            }
            return;
        }
        if (isCancellationRequested(documentId)) {
            documentProcessingJobRepo.delete(job);
            return;
        }

        metadata.setStatus(DocumentStatus.PROCESSING);
        metadata.setProgress(Math.max(metadata.getProgress() == null ? 0 : metadata.getProgress(), 2));
        metadata.setUpdatedAt(LocalDateTime.now());
        documentMetadataRepo.save(metadata);

        List<Document> parsedDocs;
        try {
            parsedDocs = parserService.parse(job.getSourceFile(), metadata.getFilename(), metadata.getContentType());
            throwIfCancelled(documentId);
            if (job.getNextChunkIndex() == 0) {
                metadata.setProgress(5);
            }
            metadata.setUpdatedAt(LocalDateTime.now());
            documentMetadataRepo.save(metadata);
        } catch (CancellationException error) {
            documentProcessingJobRepo.delete(job);
            return;
        } catch (Exception error) {
            if (isCancellationRequested(documentId) || Thread.currentThread().isInterrupted()) {
                documentProcessingJobRepo.delete(job);
                return;
            }
            markFailed(metadata, error);
            documentMetadataRepo.save(metadata);
            documentProcessingJobRepo.delete(job);
            log.error("Background processing failed for document {}", documentId, error);
            return;
        }

        try {
            ingestionService.ingestResumable(
                    metadata,
                    parsedDocs,
                    job.getNextChunkIndex(),
                    nextChunkIndex -> {
                        job.setNextChunkIndex(nextChunkIndex);
                        documentProcessingJobRepo.save(job);
                    },
                    () -> isCancellationRequested(documentId)
            );
            if (metadata.getStatus() == DocumentStatus.INDEXED || metadata.getStatus() == DocumentStatus.FAILED) {
                documentProcessingJobRepo.delete(job);
            }
        } catch (CancellationException error) {
            documentProcessingJobRepo.delete(job);
        } catch (Exception error) {
            if (isCancellationRequested(documentId)) {
                markFailed(metadata, error);
                documentMetadataRepo.save(metadata);
                log.error("Could not cancel indexing for document {}", documentId, error);
                return;
            }
            markFailed(metadata, error);
            documentMetadataRepo.save(metadata);
            log.error("Background indexing paused for document {}", documentId, error);
        }
    }

    private void processGuestDocument(
            String guestSessionId,
            UUID documentId,
            byte[] fileBytes,
            String fileName,
            String contentType
    ) {
        DocumentMetadata metadata;
        try {
            metadata = guestWorkspaceService.requireDocument(guestSessionId, documentId);
        } catch (RuntimeException error) {
            log.warn("Queued guest document {} is no longer available", documentId, error);
            return;
        }

        try {
            throwIfCancelled(documentId);
            metadata.setStatus(DocumentStatus.PROCESSING);
            metadata.setProgress(2);
            metadata.setUpdatedAt(LocalDateTime.now());
            List<Document> parsedDocs = parserService.parse(fileBytes, fileName, contentType);
            throwIfCancelled(documentId);
            metadata.setProgress(5);
            metadata.setUpdatedAt(LocalDateTime.now());

            List<String> vectorIds = ingestionService.ingestForGuest(
                    metadata,
                    parsedDocs,
                    guestWorkspaceService.vectorStore(guestSessionId),
                    () -> isCancellationRequested(documentId)
            );
            guestWorkspaceService.addDocument(guestSessionId, metadata, vectorIds);
        } catch (CancellationException error) {
            log.info("Indexing cancelled for guest document {}", documentId);
        } catch (Exception error) {
            if (isCancellationRequested(documentId)) {
                markFailed(metadata, error);
                guestWorkspaceService.addDocument(guestSessionId, metadata, List.of());
                log.error("Could not cancel indexing for guest document {}", documentId, error);
                return;
            }
            markFailed(metadata, error);
            guestWorkspaceService.addDocument(guestSessionId, metadata, List.of());
            log.error("Background processing failed for guest document {}", documentId, error);
        }
    }

    private boolean isCancellationRequested(UUID documentId) {
        ProcessingTask task = activeTasks.get(documentId);
        return task != null && task.isCancellationRequested();
    }

    private void throwIfCancelled(UUID documentId) {
        if (isCancellationRequested(documentId) || Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Document indexing cancelled.");
        }
    }

    private void markFailed(DocumentMetadata metadata, Exception error) {
        metadata.setStatus(DocumentStatus.FAILED);
        metadata.setErrorMessage(error.getMessage() == null
                ? "Document processing failed. Check the backend logs."
                : error.getMessage());
        metadata.setProgress(0);
        metadata.setUpdatedAt(LocalDateTime.now());
    }

    private final class ProcessingTask extends FutureTask<Void> {
        private final UUID documentId;
        private final Object lifecycleLock = new Object();
        private final CountDownLatch finished = new CountDownLatch(1);
        private final AtomicBoolean cancellationRequested = new AtomicBoolean();
        private boolean started;

        private ProcessingTask(UUID documentId, Runnable work) {
            super(() -> {
                work.run();
                return null;
            });
            this.documentId = documentId;
        }

        @Override
        public void run() {
            synchronized (lifecycleLock) {
                if (isCancelled()) {
                    finish();
                    return;
                }
                started = true;
            }
            try {
                super.run();
            } finally {
                finish();
            }
        }

        @Override
        protected void done() {
            synchronized (lifecycleLock) {
                if (!started) {
                    finish();
                }
            }
        }

        private void cancelAndWait() {
            cancellationRequested.set(true);
            cancel(true);
            try {
                finished.await();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for indexing to stop.", error);
            }
        }

        private boolean isCancellationRequested() {
            return cancellationRequested.get();
        }

        private void finish() {
            finished.countDown();
            activeTasks.remove(documentId, this);
        }
    }
}
