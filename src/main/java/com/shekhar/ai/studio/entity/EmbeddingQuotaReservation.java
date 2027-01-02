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

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "embedding_quota_reservation")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class EmbeddingQuotaReservation {

    @Id
    private UUID id;

    @Column(nullable = false)
    private LocalDateTime reservedAt;

    @Column(nullable = false)
    private int tokens;

    @Column(name = "document_indexing", nullable = false)
    private boolean documentIndexing;
}
