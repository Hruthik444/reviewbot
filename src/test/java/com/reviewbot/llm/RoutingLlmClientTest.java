package com.reviewbot.llm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RoutingLlmClientTest {

    @Test
    void autoUsesApiWhenItSucceeds() {
        LlmClient api = mock(LlmClient.class);
        LlmClient ollama = mock(LlmClient.class);
        when(api.complete("system", "user")).thenReturn("API response");

        RoutingLlmClient router = new RoutingLlmClient(api, ollama, "auto");

        assertEquals("API response", router.complete("system", "user"));
        verify(api).complete("system", "user");
    }

    @Test
    void autoFallsBackToOllamaWhenApiFails() {
        LlmClient api = mock(LlmClient.class);
        LlmClient ollama = mock(LlmClient.class);
        when(api.complete("system", "user")).thenThrow(new IllegalStateException("API unavailable"));
        when(ollama.complete("system", "user")).thenReturn("Local response");

        RoutingLlmClient router = new RoutingLlmClient(api, ollama, "auto");

        assertEquals("Local response", router.complete("system", "user"));
        verify(api).complete("system", "user");
        verify(ollama).complete("system", "user");
    }

    @Test
    void explicitProviderDoesNotFallBack() {
        LlmClient api = mock(LlmClient.class);
        LlmClient ollama = mock(LlmClient.class);
        when(api.complete("system", "user")).thenThrow(new IllegalStateException("API unavailable"));

        RoutingLlmClient router = new RoutingLlmClient(api, ollama, "api");

        assertThrows(IllegalStateException.class, () -> router.complete("system", "user"));
    }
}