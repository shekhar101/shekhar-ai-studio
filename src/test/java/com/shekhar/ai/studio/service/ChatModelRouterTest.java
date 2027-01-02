package com.shekhar.ai.studio.service;

import com.shekhar.ai.studio.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatModelRouterTest {

    @Test
    void requiresTheSelectedModelsProviderKey() {
        ChatModelRouter router = router();

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> router.getClient("openai/gpt-4o-mini")
        );

        assertTrue(error.getMessage().contains("openai"));
    }

    @Test
    void rejectsModelsThatAreNotConfigured() {
        ChatModelRouter router = router();

        assertThrows(IllegalArgumentException.class, () -> router.getClient("unconfigured/model"));
    }

    @Test
    void requiresNvidiaApiKeyForQwenModel() {
        ChatModelRouter router = router();

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> router.getClient("qwen/qwen4-35b-a3b")
        );

        assertTrue(error.getMessage().contains("nvidia"));
    }

    @Test
    void configuresQwenWithNvidiaCatalogModelName() {
        AppProperties.ChatProperties chat = new AppProperties().getChat();
        AppProperties.ModelOption option = chat.getModels().stream()
                .filter(model -> model.getId().equals("qwen/qwen4-35b-a3b"))
                .findFirst()
                .orElseThrow();

        assertEquals("qwen/qwen4-35b-a3b", chat.getDefaultModel());
        assertEquals("qwen/qwen4-35b-a3b", option.getModel());
    }

    private ChatModelRouter router() {
        return new ChatModelRouter(
                new AppProperties(),
                null,
                new WebSearchTool(RestClient.builder(), "")
        );
    }
}
