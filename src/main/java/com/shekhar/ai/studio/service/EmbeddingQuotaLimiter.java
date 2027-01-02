package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.entity.EmbeddingQuotaReservation;
import com.shekhar.ai.studio.repository.EmbeddingQuotaReservationRepo;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

@Component
public class EmbeddingQuotaLimiter {

    private final int totalTokensPerMinute;
    private final int uploadTokensPerMinute;
    private final EmbeddingQuotaReservationRepo reservationRepo;

    public EmbeddingQuotaLimiter(
            AppProperties appProperties,
            EmbeddingQuotaReservationRepo reservationRepo
    ) {
        this.totalTokensPerMinute = appProperties.getRag().getEmbeddingTokensPerMinute();
        this.uploadTokensPerMinute = appProperties.getRag().getEmbeddingUploadTokensPerMinute();
        this.reservationRepo = reservationRepo;
        if (totalTokensPerMinute <= 0 || uploadTokensPerMinute <= 0
                || uploadTokensPerMinute > totalTokensPerMinute) {
            throw new IllegalArgumentException("Embedding tokens per minute must be positive");
        }
    }

    public synchronized void acquireDocumentTokens(int tokens) throws InterruptedException {
        acquire(tokens, true);
    }

    public synchronized void acquireQueryTokens(int tokens) throws InterruptedException {
        acquire(tokens, false);
    }

    private void acquire(int tokens, boolean documentIndexing) throws InterruptedException {
        if (tokens <= 0) {
            return;
        }
        if (tokens > totalTokensPerMinute || (documentIndexing && tokens > uploadTokensPerMinute)) {
            throw new IllegalArgumentException("Embedding batch exceeds the configured tokens-per-minute budget");
        }

        while (true) {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime cutoff = now.minusMinutes(1);
            reservationRepo.deleteExpiredBefore(cutoff);
            var reservations = reservationRepo.findByReservedAtAfterOrderByReservedAtAsc(cutoff);
            int reservedTokens = reservations.stream().mapToInt(EmbeddingQuotaReservation::getTokens).sum();
            int reservedUploadTokens = reservations.stream()
                    .filter(EmbeddingQuotaReservation::isDocumentIndexing)
                    .mapToInt(EmbeddingQuotaReservation::getTokens)
                    .sum();
            if (reservedTokens + tokens <= totalTokensPerMinute
                    && (!documentIndexing || reservedUploadTokens + tokens <= uploadTokensPerMinute)) {
                reservationRepo.saveAndFlush(EmbeddingQuotaReservation.builder()
                        .id(UUID.randomUUID())
                        .reservedAt(now)
                        .tokens(tokens)
                        .documentIndexing(documentIndexing)
                        .build());
                return;
            }

            long waitMillis = Duration.between(now, reservations.getFirst().getReservedAt().plusMinutes(1)).toMillis();
            long waitNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(1, waitMillis));
            TimeUnit.NANOSECONDS.timedWait(this, Math.max(1, waitNanos));
        }
    }
}
