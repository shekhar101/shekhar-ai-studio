package com.shekhar.ai.studio.service;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.config.ProjectConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
@RequiredArgsConstructor
public class ChatModelRouter {

    private static final String OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1";
    private static final String NVIDIA_BASE_URL = "https://integrate.api.nvidia.com/v1";

    private final AppProperties appProperties;
    private final ChatMemory chatMemory;
    private final ConcurrentMap<String, ChatClient> clients = new ConcurrentHashMap<>();

    public ChatClient getClient(String requestedModel) {
        String modelId = StringUtils.hasText(requestedModel)
                ? requestedModel
                : appProperties.getChat().getDefaultModel();

        AppProperties.ModelOption option = appProperties.getChat().getModels().stream()
                .filter(model -> model.getId().equals(modelId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported chat model: " + modelId));

        if (!StringUtils.hasText(option.getApiKey())) {
            throw new IllegalArgumentException("Missing API key for the selected model's " +
                    option.getProvider() + " provider. Configure its API key in the backend environment.");
        }

        return clients.computeIfAbsent(modelId, ignored -> createClient(option));
    }

    private ChatClient createClient(AppProperties.ModelOption option) {
        String provider = option.getProvider().toLowerCase(Locale.ROOT);
        ChatModel model = switch (provider) {
            case "openai" -> openAiModel(option, "https://api.openai.com/v1");
            case "openrouter" -> openAiModel(option, OPENROUTER_BASE_URL);
            case "nvidia" -> nvidiaModel(option);
            case "anthropic" -> AnthropicChatModel.builder()
                    .options(AnthropicChatOptions.builder()
                            .apiKey(option.getApiKey())
                            .model(option.getModel())
                            .build())
                    .build();
            case "google" -> googleModel(option);
            default -> throw new IllegalArgumentException("Unsupported chat provider: " + option.getProvider());
        };

        return ChatClient.builder(model)
                .defaultSystem(ProjectConfig.CHAT_SYSTEM_PROMPT)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }

    private ChatModel openAiModel(AppProperties.ModelOption option, String baseUrl) {
        return OpenAiChatModel.builder()
                .options(openAiOptions(option, baseUrl).build())
                .build();
    }

    private ChatModel nvidiaModel(AppProperties.ModelOption option) {
        OpenAiChatOptions options = openAiOptions(option, NVIDIA_BASE_URL)
                .temperature(0.5)
                .maxTokens(1024)
                .timeout(Duration.ofMinutes(3))
                .extraBody(Map.of("chat_template_kwargs", Map.of("enable_thinking", true)))
                .build();

        return OpenAiChatModel.builder().options(options).build();
    }

    private OpenAiChatOptions.Builder openAiOptions(AppProperties.ModelOption option, String baseUrl) {
        return OpenAiChatOptions.builder()
                .apiKey(option.getApiKey())
                .baseUrl(baseUrl)
                .model(option.getModel())
                .temperature(0.2);
    }

    private ChatModel googleModel(AppProperties.ModelOption option) {
        Client client = Client.builder()
                .apiKey(option.getApiKey())
                .httpOptions(HttpOptions.builder().apiVersion("v1beta").build())
                .build();
        return GoogleGenAiChatModel.builder()
                .genAiClient(client)
                .options(GoogleGenAiChatOptions.builder()
                        .model(option.getModel())
                        .temperature(0.2)
                        .build())
                .build();
    }
}
