package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.entity.EmbeddingQuotaReservation;
import com.shekhar.ai.studio.repository.EmbeddingQuotaReservationRepo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EmbeddingQuotaLimiterTest {

    @Test
    void persistsTokenReservationsForTheRollingMinute() throws InterruptedException {
        AppProperties properties = new AppProperties();
        properties.getRag().setEmbeddingTokensPerMinute(100);
        properties.getRag().setEmbeddingUploadTokensPerMinute(75);
        EmbeddingQuotaReservationRepo repository = mock(EmbeddingQuotaReservationRepo.class);
        when(repository.findByReservedAtAfterOrderByReservedAtAsc(any())).thenReturn(List.of());
        EmbeddingQuotaLimiter limiter = new EmbeddingQuotaLimiter(properties, repository);

        limiter.acquireDocumentTokens(75);

        verify(repository).saveAndFlush(argThat(
                reservation -> reservation.getTokens() == 75 && reservation.isDocumentIndexing()
        ));
    }

    @Test
    void rejectsReservationsLargerThanThePerMinuteBudget() throws InterruptedException {
        AppProperties properties = new AppProperties();
        properties.getRag().setEmbeddingTokensPerMinute(100);
        properties.getRag().setEmbeddingUploadTokensPerMinute(75);
        EmbeddingQuotaReservationRepo repository = mock(EmbeddingQuotaReservationRepo.class);
        EmbeddingQuotaLimiter limiter = new EmbeddingQuotaLimiter(properties, repository);

        assertThrows(IllegalArgumentException.class, () -> limiter.acquireDocumentTokens(76));

        verifyNoInteractions(repository);
    }

    @Test
    void queryEmbeddingsShareTheTotalBudgetWithDocumentIndexing() throws InterruptedException {
        AppProperties properties = new AppProperties();
        properties.getRag().setEmbeddingTokensPerMinute(100);
        properties.getRag().setEmbeddingUploadTokensPerMinute(75);
        EmbeddingQuotaReservationRepo repository = mock(EmbeddingQuotaReservationRepo.class);
        when(repository.findByReservedAtAfterOrderByReservedAtAsc(any())).thenReturn(List.of(
                EmbeddingQuotaReservation.builder()
                        .id(java.util.UUID.randomUUID())
                        .reservedAt(java.time.LocalDateTime.now())
                        .tokens(60)
                        .documentIndexing(true)
                        .build()
        ));
        EmbeddingQuotaLimiter limiter = new EmbeddingQuotaLimiter(properties, repository);

        limiter.acquireQueryTokens(40);

        verify(repository).saveAndFlush(argThat(
                reservation -> reservation.getTokens() == 40 && !reservation.isDocumentIndexing()
        ));
    }
}
