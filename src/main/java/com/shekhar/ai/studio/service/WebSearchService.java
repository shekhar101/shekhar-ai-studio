package com.shekhar.ai.studio.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shekhar.ai.studio.config.AppProperties;
import com.shekhar.ai.studio.dto.WebSearchResultDto;
import com.shekhar.ai.studio.exception.WebSearchException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WebSearchService {
    private static final Logger log = LoggerFactory.getLogger(WebSearchService.class);
    private static final String ENDPOINT = "https://api.tavily.com/search";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final AppProperties appProperties;

    public List<WebSearchResultDto> search(String query, Integer maxResults) {
        String apiKey = appProperties.getWebSearch().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new WebSearchException("Web search is enabled but TAVILY_API_KEY is not configured.");
        }

        int effectiveMaxResults = maxResults != null && maxResults > 0
                ? maxResults
                : appProperties.getWebSearch().getMaxResults();

        RestClient client = RestClient.create();

        try {
            String responseBody = client.post()
                    .uri(ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "api_key", apiKey,
                            "query", query,
                            "search_depth", "basic",
                            "max_results", effectiveMaxResults
                    ))
                    .retrieve()
                    .body(String.class);

            JsonNode response = responseBody == null ? null : OBJECT_MAPPER.readTree(responseBody);

            if (response == null || !response.has("results")) {
                throw new WebSearchException("The web search provider returned an invalid response.");
            }

            List<WebSearchResultDto> results = new ArrayList<>();
            for (JsonNode item : response.path("results")) {
                results.add(WebSearchResultDto.builder()
                        .title(item.path("title").asText("Untitled"))
                        .url(item.path("url").asText(""))
                        .content(item.path("content").asText(""))
                        .score(item.path("score").isNumber() ? item.path("score").doubleValue() : null)
                        .build());
            }
            log.info("Retrieved {} web search results for query: '{}'", results.size(), query);
            return results;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            log.error("Tavily returned HTTP {} for query: '{}'", status, query, e);
            if (status == 401 || status == 403) {
                throw new WebSearchException("Tavily rejected the API key. Verify TAVILY_API_KEY.", e);
            }
            if (status == 429) {
                throw new WebSearchException("Tavily rate limit or usage quota reached.", e);
            }
            throw new WebSearchException("Tavily web search returned HTTP " + status + ".", e);
        } catch (ResourceAccessException e) {
            log.error("Could not connect to Tavily for query: '{}'", query, e);
            throw new WebSearchException("Could not connect to Tavily. Check backend outbound network, DNS, and TLS.", e);
        } catch (RestClientException e) {
            log.error("Could not process Tavily response for query: '{}'", query, e);
            throw new WebSearchException(
                    "Could not process Tavily response (" + e.getClass().getSimpleName() + "). Check backend logs.",
                    e
            );
        } catch (Exception e) {
            log.error("Web search failed for query: '{}'", query, e);
            if (e instanceof WebSearchException webSearchException) {
                throw webSearchException;
            }
            throw new WebSearchException(
                    "Unexpected web search failure (" + e.getClass().getSimpleName() + "). Check backend logs.",
                    e
            );
        }
    }
}
