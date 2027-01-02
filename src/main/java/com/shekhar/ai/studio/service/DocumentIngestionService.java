package com.shekhar.ai.studio.service;


import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.exception.DocumentProcessingException;
import com.shekhar.ai.studio.repository.DocumentMetadataRepo;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    private static final Logger log= LoggerFactory.getLogger(DocumentIngestionService.class);

    private  final VectorStore vectorStore;
    private final DocumentMetadataRepo documentMetadataRepo;
    private final AppProperties appProperties;
    private final EmbeddingQuotaLimiter embeddingQuotaLimiter;

    public int ingest(DocumentMetadata metadata, List<Document> parsedDocs) {
        return ingest(metadata, parsedDocs, vectorStore, true, 0, ignored -> {}, () -> false).size();
    }

    public int ingestResumable(
            DocumentMetadata metadata,
            List<Document> parsedDocs,
            int nextChunkIndex,
            IntConsumer checkpoint
    ) {
        return ingestResumable(metadata, parsedDocs, nextChunkIndex, checkpoint, () -> false);
    }

    public int ingestResumable(
            DocumentMetadata metadata,
            List<Document> parsedDocs,
            int nextChunkIndex,
            IntConsumer checkpoint,
            BooleanSupplier cancellationRequested
    ) {
        return ingest(metadata, parsedDocs, vectorStore, true, nextChunkIndex, checkpoint, cancellationRequested).size();
    }

    public List<String> ingestForGuest(DocumentMetadata metadata, List<Document> parsedDocs, VectorStore sessionVectorStore) {
        return ingestForGuest(metadata, parsedDocs, sessionVectorStore, () -> false);
    }

    public List<String> ingestForGuest(
            DocumentMetadata metadata,
            List<Document> parsedDocs,
            VectorStore sessionVectorStore,
            BooleanSupplier cancellationRequested
    ) {
        return ingest(metadata, parsedDocs, sessionVectorStore, false, 0, ignored -> {}, cancellationRequested)
                .stream()
                .map(Document::getId)
                .toList();
    }

    private List<Document> ingest(
            DocumentMetadata metadata,
            List<Document> parsedDocs,
            VectorStore targetVectorStore,
            boolean persistMetadata,
            int nextChunkIndex,
            IntConsumer checkpoint,
            BooleanSupplier cancellationRequested
    ) {
        log.info("Ingesting document [id={}, name={}, pages={}]", metadata.getId(),metadata.getFilename(), metadata.getFileSize());

        List<Document> enrichedChunks = List.of();
        try{
            checkCancellation(cancellationRequested);

            metadata.setStatus(DocumentStatus.PROCESSING);
            metadata.setTotalPages(parsedDocs.size());
            if (nextChunkIndex == 0) {
                metadata.setProgress(5);
            }

            TokenTextSplitter tokenTextSplitter= TokenTextSplitter.builder()
                    .withChunkSize(appProperties.getRag().getChunkSize())
                    .withMinChunkSizeChars(appProperties.getRag().getMinChunkSizeChars())
                    .withMinChunkLengthToEmbed(appProperties.getRag().getMinChunkLengthToEmbed())
                    .withMaxNumChunks(appProperties.getRag().getMaxNumChunks())
                    .withKeepSeparator(true)
                    .build();


            List<Document> chunks = tokenTextSplitter.apply(parsedDocs);
            if(chunks.isEmpty()){
                metadata.setStatus(DocumentStatus.FAILED);
                metadata.setErrorMessage("Document appears to be empty or unscannable");
                metadata.setProgress(0);
                if (persistMetadata) {
                    documentMetadataRepo.save(metadata);
                }
                return List.of();
            }


//            2. Meta data enrichment on each chunk
            enrichedChunks = new ArrayList<>();
            for (int i = 0; i < chunks.size(); i++){
                Document chunk = chunks.get(i);
                Map<String, Object> enrichedMetadata = new HashMap<>(chunk.getMetadata());
                enrichedMetadata.put("documentId", metadata.getId().toString());
                enrichedMetadata.put("fileName", metadata.getFilename());
                enrichedMetadata.put("contentType", metadata.getContentType());
                enrichedMetadata.put("chunkIndex", i);
//                this step is very important for user based document
                if (metadata.getUser() != null && metadata.getUser().getId() != null) {
                    enrichedMetadata.put("userId", metadata.getUser().getId().toString());
                }
                // Preserve or calculate page number if available
                Object pageNumber = chunk.getMetadata().get("page_number");
                if (pageNumber == null) {
                    pageNumber = chunk.getMetadata().get("pageNumber");

                }

                if (pageNumber != null) {
                    enrichedMetadata.put("pageNumber", pageNumber);
                }
                String vectorId = UUID.nameUUIDFromBytes(
                        (metadata.getId() + ":" + i).getBytes(StandardCharsets.UTF_8)
                ).toString();
                Document enrichedDoc = new Document(vectorId, chunk.getText(), enrichedMetadata);
                enrichedChunks.add(enrichedDoc);
            }

            metadata.setTotalChunks(enrichedChunks.size());
            if (nextChunkIndex < 0 || nextChunkIndex > enrichedChunks.size()) {
                throw new IllegalArgumentException("Saved document indexing checkpoint is invalid");
            }
            metadata.setProgress(10 + (90 * nextChunkIndex / enrichedChunks.size()));
            if (persistMetadata) {
                documentMetadataRepo.save(metadata);
            }

            int chunkTokenBudget = appProperties.getRag().getChunkSize();
            if (chunkTokenBudget <= 0 || appProperties.getRag().getEmbeddingBatchSize() <= 0) {
                throw new IllegalArgumentException("Embedding chunk and batch sizes must be positive");
            }
            int maxChunksPerBatch = Math.min(
                    appProperties.getRag().getEmbeddingBatchSize(),
                    appProperties.getRag().getEmbeddingUploadTokensPerMinute() / chunkTokenBudget
            );
            if (maxChunksPerBatch < 1) {
                throw new IllegalArgumentException(
                        "Embedding tokens-per-minute must be at least the configured chunk size"
                );
            }

            log.info("Writing {} vector chunks to PgVectorStore for document: {}", enrichedChunks.size(), metadata.getFilename());
            for (int start = nextChunkIndex; start < enrichedChunks.size(); start += maxChunksPerBatch) {
                checkCancellation(cancellationRequested);
                int end = Math.min(start + maxChunksPerBatch, enrichedChunks.size());
                int estimatedTokens = (end - start) * chunkTokenBudget;
                embeddingQuotaLimiter.acquireDocumentTokens(estimatedTokens);
                checkCancellation(cancellationRequested);
                targetVectorStore.add(enrichedChunks.subList(start, end));
                checkCancellation(cancellationRequested);

                int progress = 10 + (90 * end / enrichedChunks.size());
                metadata.setProgress(progress);
                metadata.setUpdatedAt(LocalDateTime.now());
                if (persistMetadata) {
                    documentMetadataRepo.save(metadata);
                }
                checkpoint.accept(end);
            }

            checkCancellation(cancellationRequested);
            metadata.setStatus(DocumentStatus.INDEXED);
            metadata.setTotalChunks(enrichedChunks.size());
            metadata.setProgress(100);
            metadata.setUpdatedAt(LocalDateTime.now());
            metadata.setErrorMessage(null);
            if (persistMetadata) {
                documentMetadataRepo.save(metadata);
            }
            log.info("Successfully indexed document [id={}, name={}, chunks={}]", metadata.getId(), metadata.getFilename(), enrichedChunks.size());

            return enrichedChunks;
        } catch (CancellationException ex) {
            removeIndexedChunks(targetVectorStore, enrichedChunks);
            throw ex;
        }catch (Exception ex){
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            if (cancellationRequested.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                removeIndexedChunks(targetVectorStore, enrichedChunks);
                throw new CancellationException("Document indexing cancelled.");
            }
            log.error("Failed to ingest document into vector store: {}", metadata.getFilename(), ex);
            metadata.setStatus(DocumentStatus.FAILED);
            metadata.setErrorMessage(ex.getMessage());
            metadata.setProgress(0);
            metadata.setUpdatedAt(LocalDateTime.now());
            if (persistMetadata) {
                documentMetadataRepo.save(metadata);
            }
            throw new DocumentProcessingException("Failed to index document: " + ex.getMessage(), ex);
        }
    }

    private void checkCancellation(BooleanSupplier cancellationRequested) {
        if (cancellationRequested.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Document indexing cancelled.");
        }
    }

    private void removeIndexedChunks(VectorStore targetVectorStore, List<Document> chunks) {
        if (!chunks.isEmpty()) {
            targetVectorStore.delete(chunks.stream().map(Document::getId).toList());
        }
    }
}
