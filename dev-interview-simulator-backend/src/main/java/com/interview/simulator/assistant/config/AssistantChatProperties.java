package com.interview.simulator.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "assistant.chat")
public class AssistantChatProperties {

    private String chain = "ollama";
    private Groq groq = new Groq();
    private Duration semaphoreWait = Duration.ofSeconds(20);
    private Duration defaultCooldown = Duration.ofSeconds(60);
    private Duration streamTimeout = Duration.ofMinutes(3);
    private Concurrency concurrency = new Concurrency();
    private Timeouts timeouts = new Timeouts();

    public String getChain() {
        return chain;
    }

    public void setChain(String chain) {
        this.chain = chain;
    }

    public Groq getGroq() {
        return groq;
    }

    public void setGroq(Groq groq) {
        this.groq = groq;
    }

    public Duration getSemaphoreWait() {
        return semaphoreWait;
    }

    public void setSemaphoreWait(Duration semaphoreWait) {
        this.semaphoreWait = semaphoreWait;
    }

    public Duration getDefaultCooldown() {
        return defaultCooldown;
    }

    public void setDefaultCooldown(Duration defaultCooldown) {
        this.defaultCooldown = defaultCooldown;
    }

    public Duration getStreamTimeout() {
        return streamTimeout;
    }

    public void setStreamTimeout(Duration streamTimeout) {
        this.streamTimeout = streamTimeout;
    }

    public Concurrency getConcurrency() {
        return concurrency;
    }

    public void setConcurrency(Concurrency concurrency) {
        this.concurrency = concurrency;
    }

    public Timeouts getTimeouts() {
        return timeouts;
    }

    public void setTimeouts(Timeouts timeouts) {
        this.timeouts = timeouts;
    }

    public static class Groq {

        private List<String> apiKeys = new ArrayList<>();

        public List<String> getApiKeys() {
            return apiKeys;
        }

        public void setApiKeys(List<String> apiKeys) {
            this.apiKeys = apiKeys;
        }
    }

    public static class Concurrency {

        private int groq = 4;
        private int gemini = 4;
        private int ollama = 1;

        public int getGroq() {
            return groq;
        }

        public void setGroq(int groq) {
            this.groq = groq;
        }

        public int getGemini() {
            return gemini;
        }

        public void setGemini(int gemini) {
            this.gemini = gemini;
        }

        public int getOllama() {
            return ollama;
        }

        public void setOllama(int ollama) {
            this.ollama = ollama;
        }
    }

    public static class Timeouts {

        private Duration groq = Duration.ofSeconds(20);
        private Duration gemini = Duration.ofSeconds(60);
        private Duration ollama = Duration.ofSeconds(60);

        public Duration getGroq() {
            return groq;
        }

        public void setGroq(Duration groq) {
            this.groq = groq;
        }

        public Duration getGemini() {
            return gemini;
        }

        public void setGemini(Duration gemini) {
            this.gemini = gemini;
        }

        public Duration getOllama() {
            return ollama;
        }

        public void setOllama(Duration ollama) {
            this.ollama = ollama;
        }
    }
}
