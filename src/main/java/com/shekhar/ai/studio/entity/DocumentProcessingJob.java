package com.shekhar.ai.studio.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "document_processing_job")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DocumentProcessingJob {

    @Id
    private UUID documentId;

    @Column(name = "source_file", columnDefinition = "bytea", nullable = false)
    private byte[] sourceFile;

    @Column(nullable = false)
    @Builder.Default
    private int nextChunkIndex = 0;
}
