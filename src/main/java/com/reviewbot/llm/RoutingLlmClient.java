package com.reviewbot.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/** Selects an LLM provider, optionally falling back from the hosted API to Ollama. */
public class RoutingLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(RoutingLlmClient.class);

    private final LlmClient api;
    private final LlmClient ollama;
    private final String provider;

    public RoutingLlmClient(LlmClient api, LlmClient ollama, String provider) {
        this.api = api;
        this.ollama = ollama;
        this.provider = provider == null ? "auto" : provider.toLowerCase(Locale.ROOT).trim();
        if (!this.provider.equals("api") && !this.provider.equals("ollama") && !this.provider.equals("auto")) {
            throw new IllegalArgumentException("Unknown llm.provider: " + provider);
        }
        if (this.provider.equals("api") && api == null) {
            throw new IllegalArgumentException("llm.provider=api requires API provider configuration");
        }
        if (this.provider.equals("ollama") && ollama == null) {
            throw new IllegalArgumentException("llm.provider=ollama requires Ollama provider configuration");
        }
        if (this.provider.equals("auto") && api == null && ollama == null) {
            throw new IllegalArgumentException("llm.provider=auto requires at least one configured provider");
        }
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        return switch (provider) {
            case "ollama" -> ollama.complete(systemPrompt, userPrompt);
            case "api" -> api.complete(systemPrompt, userPrompt);
            case "auto" -> completeWithFallback(systemPrompt, userPrompt);
            default -> throw new IllegalStateException("Unsupported llm.provider: " + provider);
        };
    }

    private String completeWithFallback(String systemPrompt, String userPrompt) {
        if (api == null) {
            return ollama.complete(systemPrompt, userPrompt);
        }
        try {
            return api.complete(systemPrompt, userPrompt);
        } catch (Exception apiFailure) {
            if (ollama == null) {
                throw apiFailure;
            }
            log.warn("API LLM provider failed; falling back to Ollama: {}", apiFailure.getMessage());
            return ollama.complete(systemPrompt, userPrompt);
        }
    }
}