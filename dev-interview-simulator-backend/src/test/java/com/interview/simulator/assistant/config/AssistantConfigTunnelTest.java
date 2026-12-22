package com.interview.simulator.assistant.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssistantConfigTunnelTest {

    private static final String SECRET = "secret";

    @Test
    void localHostsAreAllowedOverHttp() {
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("http://localhost:11434", SECRET));
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("http://127.0.0.1:11434", SECRET));
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("http://host.docker.internal:11434", SECRET));
    }

    @Test
    void remoteHostRequiresHttpsWhenSecretIsSet() {
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("https://ollama.example.com", SECRET));
        assertThrows(IllegalStateException.class,
                () -> AssistantConfig.requireSecureTunnel("http://ollama.example.com", SECRET));
    }

    @Test
    void remoteHostOverHttpIsAllowedWithoutSecret() {
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("http://ollama.example.com", ""));
        assertDoesNotThrow(() -> AssistantConfig.requireSecureTunnel("http://ollama.example.com", null));
    }

    @Test
    void missingHostIsRejectedWithSecret() {
        assertThrows(IllegalStateException.class, () -> AssistantConfig.requireSecureTunnel("not a url", SECRET));
    }
}
