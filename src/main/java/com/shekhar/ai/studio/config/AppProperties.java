package com.shekhar.ai.studio.config;

import jakarta.websocket.server.ServerEndpoint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Configuration
@ConfigurationProperties(prefix = "app")
@Getter
@Setter
public class AppProperties {

    private RagProperties rag = new RagProperties();
    private CorsProperties cors = new CorsProperties();
    private ChatProperties chat = new ChatProperties();

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    public static class CorsProperties {
        private String allowedOrigins = "*";
        private String allowedMethods = "GET,POST,PUT,DELETE,OPTIONS";
        private String allowedHeaders = "*";
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    public static class RagProperties {
        private int chunkSize = 600;
        private  int minChunkSizeChars=350;
        private  int minChunkLengthToEmbed=5;
        private  int maxNumChunks=10000;
        private int embeddingTokensPerMinute = 30_000;
        private int embeddingUploadTokensPerMinute = 24_000;
        private int embeddingBatchSize = 5;
//        private int chunkOverlap = 100;
        private int topK = 5;
        private double similarityThreshold = 0.0;
    }

    @Getter
    @Setter
    public static class ChatProperties {
        private String defaultModel = "qwen/qwen4-35b-a3b";
        private List<ModelOption> models = new ArrayList<>(List.of(
                new ModelOption("qwen/qwen4-35b-a3b", "Qwen4 35B A3B", "nvidia", "qwen/qwen4-35b-a3b", ""),
                new ModelOption("groq/openai-gpt-oss-20b", "Groq GPT OSS 20B", "groq", "openai/gpt-oss-20b", ""),
                new ModelOption("google/gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", "google", "gemini-3.5-flash-lite", ""),
                new ModelOption("google/gemini-helium", "Gemini Helium", "google", "gemini-helium", ""),
                new ModelOption("openai/gpt-4o-mini", "GPT-4o Mini", "openai", "gpt-4o-mini", "")
        ));
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ModelOption {
        private String id;
        private String name;
        private String provider;
        private String model;
        private String apiKey;
    }
}
