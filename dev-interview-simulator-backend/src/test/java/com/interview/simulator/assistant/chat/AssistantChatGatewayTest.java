package com.interview.simulator.assistant.chat;

import com.interview.simulator.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssistantChatGatewayTest {

    private static final Duration WAIT = Duration.ofSeconds(1);
    private static final Duration COOLDOWN = Duration.ofSeconds(60);

    @Test
    void firstStepSuccessIsReturnedWithoutCallingNextStep() {
        FakeStep first = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Réponse");
        FakeStep second = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Autre");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour");

        assertEquals("Réponse", reply);
        assertEquals(1, first.calls.get());
        assertEquals(0, second.calls.get());
    }

    @Test
    void rateLimitedStepIsPausedThenRetriedAfterPause() {
        FakeStep first = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Réponse");
        first.failureSupplier = () -> rateLimited("5");
        FakeStep second = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");
        MutableClock clock = new MutableClock();
        AssistantChatGateway gateway = gateway(List.of(first, second), clock);

        assertEquals("Secours", gateway.chat("system", List.of(), "q1"));
        assertEquals(1, first.calls.get());

        clock.advance(Duration.ofSeconds(4));
        assertEquals("Secours", gateway.chat("system", List.of(), "q2"));
        assertEquals(1, first.calls.get());

        first.failureSupplier = () -> null;
        clock.advance(Duration.ofSeconds(2));
        assertEquals("Réponse", gateway.chat("system", List.of(), "q3"));
        assertEquals(2, first.calls.get());
    }

    @Test
    void serverErrorFallsBackToNextStep() {
        FakeStep first = FakeStep.failing(ChatProvider.GROQ, "groq:model-a",
                () -> new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));
        FakeStep second = FakeStep.success(ChatProvider.GEMINI, "gemini:model", "Réponse Gemini");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour");

        assertEquals("Réponse Gemini", reply);
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
    }

    @Test
    void timeoutFallsBackToNextStep() {
        FakeStep first = FakeStep.failing(ChatProvider.OLLAMA, "ollama",
                () -> new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout")));
        FakeStep second = FakeStep.success(ChatProvider.GEMINI, "gemini:model", "Réponse Gemini");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour");

        assertEquals("Réponse Gemini", reply);
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
    }

    @Test
    void authenticationErrorMovesToNextStepWithoutRetry() {
        FakeStep first = FakeStep.failing(ChatProvider.GROQ, "groq:model-a",
                () -> HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "unauthorized",
                        HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        FakeStep second = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour");

        assertEquals("Secours", reply);
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
    }

    @Test
    void allStepsFailingReturns503Unavailable() {
        FakeStep first = FakeStep.failing(ChatProvider.GROQ, "groq:model-a",
                () -> new HttpServerErrorException(HttpStatus.BAD_GATEWAY));
        FakeStep second = FakeStep.failing(ChatProvider.OLLAMA, "ollama",
                () -> new ResourceAccessException("Connection refused"));

        ApiException exception = assertThrows(ApiException.class,
                () -> gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals(AssistantChatGateway.UNAVAILABLE_MESSAGE, exception.getMessage());
    }

    @Test
    void saturatedSemaphoreReturns503Busy() throws InterruptedException {
        FakeStep first = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Réponse");
        Semaphore semaphore = new Semaphore(1);
        semaphore.acquire();
        AssistantChatGateway gateway = new AssistantChatGateway(
                List.of(first),
                Map.of(ChatProvider.OLLAMA, semaphore),
                Duration.ofMillis(10),
                COOLDOWN,
                new MutableClock());

        ApiException exception = assertThrows(ApiException.class,
                () -> gateway.chat("system", List.of(), "Bonjour"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals(AssistantChatGateway.BUSY_MESSAGE, exception.getMessage());
        assertEquals(0, first.calls.get());
        semaphore.release();
    }

    private static AssistantChatGateway gateway(List<ChatStep> steps, Clock clock) {
        return new AssistantChatGateway(
                steps,
                Map.of(
                        ChatProvider.GROQ, new Semaphore(4),
                        ChatProvider.GEMINI, new Semaphore(4),
                        ChatProvider.OLLAMA, new Semaphore(4)),
                WAIT,
                COOLDOWN,
                clock);
    }

    private static HttpClientErrorException rateLimited(String retryAfterSeconds) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, retryAfterSeconds);
        return HttpClientErrorException.create(HttpStatusCode.valueOf(429), "too many requests",
                headers, new byte[0], StandardCharsets.UTF_8);
    }

    private static final class FakeStep implements ChatStep {

        private final ChatProvider provider;
        private final String label;
        private final String reply;
        private java.util.function.Supplier<RuntimeException> failureSupplier;
        private final AtomicInteger calls = new AtomicInteger();

        private FakeStep(ChatProvider provider, String label, String reply) {
            this.provider = provider;
            this.label = label;
            this.reply = reply;
        }

        static FakeStep success(ChatProvider provider, String label, String reply) {
            return new FakeStep(provider, label, reply);
        }

        static FakeStep failing(ChatProvider provider, String label,
                                java.util.function.Supplier<RuntimeException> failureSupplier) {
            FakeStep step = new FakeStep(provider, label, null);
            step.failureSupplier = failureSupplier;
            return step;
        }

        @Override
        public ChatProvider provider() {
            return provider;
        }

        @Override
        public String label() {
            return label;
        }

        @Override
        public String call(String systemPrompt, List<Message> history, String userMessage) {
            calls.incrementAndGet();
            RuntimeException exception = failureSupplier == null ? null : failureSupplier.get();
            if (exception != null) {
                throw exception;
            }
            return reply;
        }
    }

    private static final class MutableClock extends Clock {

        private Instant instant = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
