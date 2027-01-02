package com.shekhar.ai.studio.service;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Service
public class WebSearchTool {

    private static final int MAX_QUERY_LENGTH = 400;
    private final RestClient restClient;
    private final String apiKey;

    public WebSearchTool(
            RestClient.Builder restClientBuilder,
            @Value("${TAVILY_API_KEY:}") String apiKey
    ) {
        this.restClient = restClientBuilder.baseUrl("https://api.tavily.com").build();
        this.apiKey = apiKey;
    }

    public boolean isEnabled() {
        return StringUtils.hasText(apiKey);
    }

    @Tool(description = "Search the public web for up-to-date facts, news, weather, and other current information. Return source titles, URLs, and relevant snippets.")
    public String searchWeb(
            @ToolParam(description = "A focused web search query. Include the location for local information such as weather.")
            String query
    ) {
        if (!isEnabled()) {
            throw new IllegalStateException("Web search is unavailable because TAVILY_API_KEY is not configured.");
        }
        if (!StringUtils.hasText(query) || query.length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException("Web search query must contain 1 to " + MAX_QUERY_LENGTH + " characters.");
        }

        TavilySearchResponse response = restClient.post()
                .uri("/search")
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "query", query,
                        "topic", "general",
                        "search_depth", "basic",
                        "max_results", 5,
                        "include_published_date", true,
                        "max_age_hours", 0
                ))
                .retrieve()
                .body(TavilySearchResponse.class);

        if (response == null || response.results() == null) {
            throw new IllegalStateException("Web search provider returned an invalid response.");
        }
        if (response.results().isEmpty()) {
            return "No relevant web results were found.";
        }

        StringBuilder results = new StringBuilder();
        for (TavilySearchResult result : response.results()) {
            if (!results.isEmpty()) {
                results.append("\n\n");
            }
            results.append("Title: ").append(valueOrDefault(result.title(), "Untitled"))
                    .append("\nURL: ").append(valueOrDefault(result.url(), ""))
                    .append("\nPublished: ").append(valueOrDefault(result.published_date(), "Unknown"))
                    .append("\nSnippet: ").append(valueOrDefault(result.content(), ""));
        }
        return results.toString();
    }

    private String valueOrDefault(String value, String defaultValue) {
        return value == null ? defaultValue : value;
    }

    private record TavilySearchResponse(List<TavilySearchResult> results) {
    }

    private record TavilySearchResult(String title, String url, String published_date, String content) {
    }
}
