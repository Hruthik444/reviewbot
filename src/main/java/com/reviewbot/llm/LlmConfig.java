package com.reviewbot.llm;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

@Configuration
public class LlmConfig {

    @Bean
    @ConditionalOnExpression("'${llm.api.base-url:}' != '' and '${llm.api.model:}' != ''")
    OpenAiCompatibleLlmClient apiLlmClient(
            @Value("${llm.api.base-url}") String baseUrl,
            @Value("${llm.api.api-key:}") String apiKey,
            @Value("${llm.api.model}") String model,
            ObjectMapper objectMapper) {
        return new OpenAiCompatibleLlmClient("api", baseUrl, apiKey, model,
                Duration.ofSeconds(60), objectMapper);
    }

    @Bean
    @ConditionalOnExpression("'${llm.ollama.model:}' != ''")
    OpenAiCompatibleLlmClient ollamaLlmClient(
            @Value("${llm.ollama.base-url:http://localhost:11434/v1}") String baseUrl,
            @Value("${llm.ollama.model}") String model,
            ObjectMapper objectMapper) {
        return new OpenAiCompatibleLlmClient("ollama", baseUrl, null, model,
                Duration.ofSeconds(180), objectMapper);
    }

    @Bean
    @Primary
    LlmClient llmClient(
            @Qualifier("apiLlmClient") org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleLlmClient> api,
            @Qualifier("ollamaLlmClient") org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleLlmClient> ollama,
            @Value("${llm.provider:auto}") String provider) {
        return new RoutingLlmClient(api.getIfAvailable(() -> null),
                ollama.getIfAvailable(() -> null), provider);
    }
}