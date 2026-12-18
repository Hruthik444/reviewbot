package com.reviewbot.llm;

/** Provider-neutral interface for generating an LLM completion. */
public interface LlmClient {

    String complete(String systemPrompt, String userPrompt);
}