package com.shekhar.ai.studio.repository;

import com.shekhar.ai.studio.entity.EmbeddingQuotaReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface EmbeddingQuotaReservationRepo extends JpaRepository<EmbeddingQuotaReservation, UUID> {

    List<EmbeddingQuotaReservation> findByReservedAtAfterOrderByReservedAtAsc(LocalDateTime cutoff);

    @Modifying
    @Transactional
    @Query("delete from EmbeddingQuotaReservation reservation where reservation.reservedAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
