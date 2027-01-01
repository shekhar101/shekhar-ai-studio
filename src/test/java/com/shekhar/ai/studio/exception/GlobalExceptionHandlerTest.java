package com.shekhar.ai.studio.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    @Test
    void returnsTooManyRequestsForProviderCreditErrors() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        var response = handler.handleGeneric(new RuntimeException("429: You have no credits remaining"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
    }
}
