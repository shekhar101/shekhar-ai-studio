package com.shekhar.ai.studio.exception;

public class DocumentProcessingQueueFullException extends RuntimeException {

    public DocumentProcessingQueueFullException(Throwable cause) {
        super("The document processing queue is full. Try again shortly.", cause);
    }
}
