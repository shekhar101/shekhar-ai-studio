package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatModelRouterTest {

    @Test
    void requiresTheSelectedModelsProviderKey() {
        ChatModelRouter router = new ChatModelRouter(new AppProperties(), null);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> router.getClient("openai/gpt-4o-mini")
        );

        assertTrue(error.getMessage().contains("openai"));
    }

    @Test
    void rejectsModelsThatAreNotConfigured() {
        ChatModelRouter router = new ChatModelRouter(new AppProperties(), null);

        assertThrows(IllegalArgumentException.class, () -> router.getClient("unconfigured/model"));
    }
}
