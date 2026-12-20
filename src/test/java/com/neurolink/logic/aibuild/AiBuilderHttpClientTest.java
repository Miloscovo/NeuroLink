package com.neurolink.logic.aibuild;

import com.neurolink.config.NeuroLinkConfig.AiBuilderConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiBuilderHttpClientTest {
    @Test
    void resolvedModelsUrlHandlesTrailingSlashCompletionsAndModelsSuffixes() {
        assertEquals("https://api.openai.com/v1/models",
                new AiBuilderConfig(true, "https://api.openai.com/v1", "", "m", 30, 24, 80, 12000, 32, 10, 80).resolvedModelsUrl());
        assertEquals("https://api.openai.com/v1/models",
                new AiBuilderConfig(true, "https://api.openai.com/v1/", "", "m", 30, 24, 80, 12000, 32, 10, 80).resolvedModelsUrl());
        assertEquals("http://localhost:11434/v1/models",
                new AiBuilderConfig(true, "http://localhost:11434/v1/chat/completions", "", "m", 30, 24, 80, 12000, 32, 10, 80).resolvedModelsUrl());
        assertEquals("https://example.com/proxy/v1/models",
                new AiBuilderConfig(true, "https://example.com/proxy/v1/chat/completions/", "", "m", 30, 24, 80, 12000, 32, 10, 80).resolvedModelsUrl());
        assertEquals("https://example.com/v1/models",
                new AiBuilderConfig(true, "https://example.com/v1/models", "", "m", 30, 24, 80, 12000, 32, 10, 80).resolvedModelsUrl());
    }

    @Test
    void extractsDeduplicatesAndSortsOpenAiAndOllamaModelLists() {
        String openAi = """
                {
                  "object": "list",
                  "data": [
                    {"id": "gpt-4o-mini"},
                    {"id": "deepseek-chat"},
                    {"id": "gpt-4o-mini"},
                    {"id": "  "},
                    {"id": "claude-3-5-sonnet"}
                  ]
                }
                """;
        assertEquals(
                List.of("claude-3-5-sonnet", "deepseek-chat", "gpt-4o-mini"),
                AiBuilderHttpClient.extractModelIds(openAi)
        );

        String ollama = """
                {
                  "models": [
                    {"name": "qwen2.5-coder:14b"},
                    {"name": "llama3.1:8b"},
                    {"model": "mistral:7b"}
                  ]
                }
                """;
        assertEquals(
                List.of("llama3.1:8b", "mistral:7b", "qwen2.5-coder:14b"),
                AiBuilderHttpClient.extractModelIds(ollama)
        );

        assertEquals(List.of("alpha", "beta"), AiBuilderHttpClient.extractModelIds("[\"beta\",\"alpha\",\"beta\"]"));
        assertTrue(AiBuilderHttpClient.extractModelIds("{}").isEmpty());
        assertTrue(AiBuilderHttpClient.extractModelIds("{\"data\":[]}").isEmpty());
        assertTrue(AiBuilderHttpClient.extractModelIds("not json").isEmpty());
        assertTrue(AiBuilderHttpClient.extractModelIds("").isEmpty());
    }

    @Test
    void extractsSseStreamingContentAndClassifiesRetryableErrors() {
        java.util.stream.Stream<String> sse = java.util.stream.Stream.of(
                ": keepalive",
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\",\"reasoning_content\":\"thinking\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\"{\\\"summary\\\":\\\"hut\\\",\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\"\\\"primitives\\\":[]}\"}}]}",
                "data: [DONE]"
        );
        assertEquals("{\"summary\":\"hut\",\"primitives\":[]}", AiBuilderHttpClient.extractSseContent(sse));

        assertTrue(AiBuilderHttpClient.isRetryableHttpError(429, ""));
        assertTrue(AiBuilderHttpClient.isRetryableHttpError(503, ""));
        assertTrue(AiBuilderHttpClient.isRetryableHttpError(502, ""));
        assertTrue(AiBuilderHttpClient.isRetryableHttpError(401, "{\"error\":{\"message\":\"upstream request failed\"}}"));
        assertFalse(AiBuilderHttpClient.isRetryableHttpError(401, "{\"error\":{\"message\":\"invalid api key\"}}"));
        assertFalse(AiBuilderHttpClient.isRetryableHttpError(400, "{\"error\":{\"message\":\"bad request\"}}"));
    }
}
