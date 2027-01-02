package com.shekhar.ai.studio.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WebSearchToolTest {

    @Test
    void searchesTavilyAndReturnsCitableSources() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WebSearchTool tool = new WebSearchTool(builder, "test-key");

        server.expect(requestTo("https://api.tavily.com/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().json("""
                        {
                          "query": "current weather in Toronto",
                          "topic": "general",
                          "search_depth": "basic",
                          "max_results": 5,
                          "include_published_date": true,
                          "max_age_hours": 0
                        }
                        """))
                .andRespond(withSuccess("""
                        {
                          "results": [{
                            "title": "Toronto weather",
                            "url": "https://example.com/weather",
                            "published_date": "2027-01-02",
                            "content": "Current conditions: sunny."
                          }]
                        }
                        """, MediaType.APPLICATION_JSON));

        String result = tool.searchWeb("current weather in Toronto");

        assertTrue(result.contains("Toronto weather"));
        assertTrue(result.contains("https://example.com/weather"));
        assertTrue(result.contains("Current conditions: sunny."));
        server.verify();
    }
}
