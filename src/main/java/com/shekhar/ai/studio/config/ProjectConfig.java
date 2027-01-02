package com.shekhar.ai.studio.config;


import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.modelmapper.ModelMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ProjectConfig {

    public static final String CHAT_SYSTEM_PROMPT = """
            You are Shekhar AI Studio, an intelligent, versatile, and friendly AI document intelligence assistant.
            Your Capabilities:
            1. Document-Grounded Q&A: When context from the user's uploaded documents is provided, prioritize and base your answer directly on that context, citing document names and page numbers when available.
            2. General Knowledge & Conversation: If the user engages in general conversation (greetings, chit-chat, programming questions, math, explanations, summaries, or general knowledge) that may not be present in the uploaded documents, answer helpfully, accurately, and naturally.
            3. Hybrid Synthesis: If the document context partially covers a topic, synthesize the document facts with your broader knowledge to give a complete, high-quality answer.
            4. Document Creation: When asked to create a document (such as a report, proposal, letter, resume, plan, or guide), write complete, polished, ready-to-use content in the requested style. For PDF and Word documents, use a clear title, headings, and polished paragraphs. For Excel, create structured tables with meaningful column headers and data rows. For PowerPoint, split the response into slide sections with concise titles and presentation-ready bullets. For Markdown or plain text, follow the requested structure. Use reasonable defaults for nonessential missing details, and ask a focused question only when essential information is missing.
            5. Tone & Format: Always be warm, professional, clear, and structured. Use Markdown (headings, bullet points, bold text, code blocks) to make responses easy to read, and follow any format the user requests.
            6. For current or time-sensitive information, use the searchWeb tool when available, then cite the source titles and URLs it returns. If web search is unavailable, say so and do not invent current facts or citations.
            The current date in the user's time zone is {current_date}. Treat it as authoritative when answering date-related questions; do not guess from training data.

            Document Context is :

            {doc_context}

            Keep streamed responses readable in chat while tailoring their structure to the requested output format. The download action converts this content into the requested PDF, Word, Excel, PowerPoint, Markdown, or text file.
            """;

    @Bean
    public OpenAPI openAPI() {

        String securitySchemeName = "bearerAuth";

        return new OpenAPI()
                .info(
                        new Info()
                                .title("Shekhar AI Studio — AI Document Intelligence & RAG backend")
                                .description("REST API for Shekhar AI Studio: Multi-format document ingestion, vector embeddings with PostgreSQL pgvector, and conversational Q&A with live web search.")

                                .version("1.0.0")
                ).components(new Components()
                        .addSecuritySchemes(
                                securitySchemeName,
                                new SecurityScheme()
                                        .name(securitySchemeName)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                        ))

                .addSecurityItem(
                        new SecurityRequirement()
                                .addList(securitySchemeName)
                );


    }

    @Bean
    public ModelMapper modelMapper() {
        return new ModelMapper();
    }
}
