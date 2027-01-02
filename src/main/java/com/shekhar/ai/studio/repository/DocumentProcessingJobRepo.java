package com.shekhar.ai.studio.repository;

import com.shekhar.ai.studio.entity.DocumentProcessingJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DocumentProcessingJobRepo extends JpaRepository<DocumentProcessingJob, UUID> {
}
