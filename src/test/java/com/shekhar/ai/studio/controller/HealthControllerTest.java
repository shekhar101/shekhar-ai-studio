package com.shekhar.ai.studio.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthControllerTest {

    private final HealthController controller = new HealthController();

    @Test
    void reportsServiceAsUp() {
        var response = controller.getHealth();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().getSuccess());
        assertEquals("UP", response.getBody().getData());
    }
}
