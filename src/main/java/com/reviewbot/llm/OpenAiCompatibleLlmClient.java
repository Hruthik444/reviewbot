package com.reviewbot.llm;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** OpenAI Chat Completions compatible client (works with hosted APIs and Ollama). */
public class OpenAiCompatibleLlmClient implements LlmClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final String name;

    public OpenAiCompatibleLlmClient(String name, String baseUrl, String apiKey,
                                     String model, Duration readTimeout,
                                     ObjectMapper objectMapper) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException(name + " LLM base URL must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException(name + " LLM model must not be blank");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(readTimeout);

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory);
        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("Authorization", "Bearer " + apiKey);
        }
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
        this.model = model;
        this.name = name;
    }

    public String name() {
        return name;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        Map<String, Object> request = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                ),
                "temperature", 0.1
        );

        try {
            String response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(response);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.isNull() || content.asString().isBlank()) {
                throw new IllegalStateException(name + " returned an empty completion");
            }
            return content.asString();
        } catch (RestClientException e) {
            throw new LlmProviderException(name + " LLM request failed: " + e.getMessage(), e);
        } catch (LlmProviderException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmProviderException(name + " returned an unreadable response", e);
        }
    }
}