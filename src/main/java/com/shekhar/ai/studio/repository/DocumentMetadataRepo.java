package com.shekhar.ai.studio.repository;

import com.shekhar.ai.studio.entity.DocumentMetadata;
import com.shekhar.ai.studio.entity.DocumentStatus;
import com.shekhar.ai.studio.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentMetadataRepo extends JpaRepository<DocumentMetadata, UUID> {

    List<DocumentMetadata> findByStatus(DocumentStatus status);

    List<DocumentMetadata> findByStatusIn(List<DocumentStatus> statuses);

    List<DocumentMetadata> findAllByOrderByCreatedAtDesc();


    List<DocumentMetadata> findByUserOrderByCreatedAtDesc(User user);

    Optional<DocumentMetadata> findByIdAndUser(UUID id, User user);

    @Override
    @EntityGraph(attributePaths = "user")
    Optional<DocumentMetadata> findById(UUID id);

    boolean existsByUser_IdAndContentHash(Long userId, String contentHash);

}
