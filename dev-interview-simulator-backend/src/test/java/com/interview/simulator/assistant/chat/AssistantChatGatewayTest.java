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
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantChatGatewayTest {

    private static final Duration WAIT = Duration.ofSeconds(1);
    private static final Duration COOLDOWN = Duration.ofSeconds(60);
    private static final Duration BLOCK_TIMEOUT = Duration.ofSeconds(5);
    private static final Map<ChatProvider, Duration> STREAM_TIMEOUTS = Map.of(
            ChatProvider.GROQ, Duration.ofSeconds(2),
            ChatProvider.GEMINI, Duration.ofSeconds(2),
            ChatProvider.OLLAMA, Duration.ofSeconds(2));

    @Test
    void firstStepSuccessIsReturnedWithoutCallingNextStep() {
        FakeStep first = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Réponse");
        FakeStep second = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Autre");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour").reply();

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

        assertEquals("Secours", gateway.chat("system", List.of(), "q1").reply());
        assertEquals(1, first.calls.get());

        clock.advance(Duration.ofSeconds(4));
        assertEquals("Secours", gateway.chat("system", List.of(), "q2").reply());
        assertEquals(1, first.calls.get());

        first.failureSupplier = null;
        clock.advance(Duration.ofSeconds(2));
        assertEquals("Réponse", gateway.chat("system", List.of(), "q3").reply());
        assertEquals(2, first.calls.get());
    }

    @Test
    void serverErrorFallsBackToNextStep() {
        FakeStep first = FakeStep.failing(ChatProvider.GROQ, "groq:model-a",
                () -> new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));
        FakeStep second = FakeStep.success(ChatProvider.GEMINI, "gemini:model", "Réponse Gemini");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour").reply();

        assertEquals("Réponse Gemini", reply);
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
    }

    @Test
    void timeoutFallsBackToNextStep() {
        FakeStep first = FakeStep.failing(ChatProvider.OLLAMA, "ollama",
                () -> new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout")));
        FakeStep second = FakeStep.success(ChatProvider.GEMINI, "gemini:model", "Réponse Gemini");

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour").reply();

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

        String reply = gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour").reply();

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
                () -> gateway(List.of(first, second), new MutableClock()).chat("system", List.of(), "Bonjour").reply());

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
                STREAM_TIMEOUTS,
                Duration.ofMillis(10),
                COOLDOWN,
                new MutableClock());

        ApiException exception = assertThrows(ApiException.class,
                () -> gateway.chat("system", List.of(), "Bonjour").reply());

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals(AssistantChatGateway.BUSY_MESSAGE, exception.getMessage());
        assertEquals(0, first.calls.get());
        semaphore.release();
    }

    @Test
    void requestsRotateAcrossStepsOfSameGroupBeforeFallback() {
        FakeStep first = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#1", "groq:model", "Réponse 1");
        FakeStep second = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#2", "groq:model", "Réponse 2");
        FakeStep third = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#3", "groq:model", "Réponse 3");
        FakeStep fallback = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");
        AssistantChatGateway gateway = gateway(List.of(first, second, third, fallback), new MutableClock());

        assertEquals("Réponse 1", gateway.chat("system", List.of(), "q1").reply());
        assertEquals("Réponse 2", gateway.chat("system", List.of(), "q2").reply());
        assertEquals("Réponse 3", gateway.chat("system", List.of(), "q3").reply());
        assertEquals("Réponse 1", gateway.chat("system", List.of(), "q4").reply());
        assertEquals(2, first.calls.get());
        assertEquals(1, second.calls.get());
        assertEquals(1, third.calls.get());
        assertEquals(0, fallback.calls.get());
    }

    @Test
    void rateLimitedKeyIsPausedWhileOtherKeysServe() {
        FakeStep first = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#1", "groq:model", "Réponse 1");
        first.failureSupplier = () -> rateLimited("5");
        FakeStep second = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#2", "groq:model", "Réponse 2");
        MutableClock clock = new MutableClock();
        AssistantChatGateway gateway = gateway(List.of(first, second), clock);

        assertEquals("Réponse 2", gateway.chat("system", List.of(), "q1").reply());
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());

        assertEquals("Réponse 2", gateway.chat("system", List.of(), "q2").reply());
        assertEquals(1, first.calls.get());
        assertEquals(2, second.calls.get());

        first.failureSupplier = null;
        clock.advance(Duration.ofSeconds(5));
        assertEquals("Réponse 1", gateway.chat("system", List.of(), "q3").reply());
        assertEquals(2, first.calls.get());
    }

    @Test
    void allKeysOfGroupPausedFallsBackToNextGroup() {
        FakeStep first = FakeStep.failingInGroup(ChatProvider.GROQ, "groq:model#1", "groq:model",
                () -> rateLimited("60"));
        FakeStep second = FakeStep.failingInGroup(ChatProvider.GROQ, "groq:model#2", "groq:model",
                () -> rateLimited("60"));
        FakeStep fallback = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");
        AssistantChatGateway gateway = gateway(List.of(first, second, fallback), new MutableClock());

        assertEquals("Secours", gateway.chat("system", List.of(), "q1").reply());
        assertEquals("Secours", gateway.chat("system", List.of(), "q2").reply());
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
        assertEquals(2, fallback.calls.get());
    }

    @Test
    void resultReportsRotatedGroupAndCountsOnlySkippedGroups() {
        FakeStep keyOne = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#1", "groq:model", "Réponse 1");
        FakeStep keyTwo = FakeStep.successInGroup(ChatProvider.GROQ, "groq:model#2", "groq:model", "Réponse 2");
        FakeStep fallback = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");
        AssistantChatGateway gateway = gateway(List.of(keyOne, keyTwo, fallback), new MutableClock());

        ChatResult first = gateway.chat("system", List.of(), "q1");

        assertEquals("Réponse 1", first.reply());
        assertEquals("groq:model", first.step());
        assertEquals(0, first.fallbackCount());

        FakeStep failingKeyOne = FakeStep.failingInGroup(ChatProvider.GROQ, "groq:model#1", "groq:model",
                () -> new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));
        FakeStep failingKeyTwo = FakeStep.failingInGroup(ChatProvider.GROQ, "groq:model#2", "groq:model",
                () -> new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));
        ChatResult fallbackResult = gateway(List.of(failingKeyOne, failingKeyTwo, fallback), new MutableClock())
                .chat("system", List.of(), "q1");

        assertEquals("Secours", fallbackResult.reply());
        assertEquals("ollama", fallbackResult.step());
        assertEquals(1, fallbackResult.fallbackCount());
    }

    @Test
    void streamFallsBackToNextStepWhenFailingBeforeFirstChunk() {
        FakeStep first = FakeStep.failing(ChatProvider.GROQ, "groq:model-a",
                () -> new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));
        FakeStep second = FakeStep.success(ChatProvider.GEMINI, "gemini:model", "Réponse en direct");

        List<ChatStreamPart> parts = gateway(List.of(first, second), new MutableClock())
                .stream("system", List.of(), "Bonjour").collectList().block(BLOCK_TIMEOUT);

        assertEquals("Réponse en direct", joinedDeltas(parts));
        ChatStreamPart.Completed completed = (ChatStreamPart.Completed) parts.get(parts.size() - 1);
        assertEquals("gemini:model", completed.step());
        assertEquals(1, completed.fallbackCount());
        assertEquals(1, first.calls.get());
        assertEquals(1, second.calls.get());
    }

    @Test
    void streamFailureAfterFirstChunkDoesNotFallBack() {
        FakeStep first = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Début de réponse");
        first.midStreamFailure = new IllegalStateException("coupure");
        FakeStep second = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Secours");
        Semaphore ollamaSemaphore = new Semaphore(1);
        AssistantChatGateway gateway = gateway(List.of(first, second), ollamaSemaphore, STREAM_TIMEOUTS);

        assertThrows(IllegalStateException.class,
                () -> gateway.stream("system", List.of(), "Bonjour").collectList().block(BLOCK_TIMEOUT));

        assertEquals(0, second.calls.get());
        assertEquals(1, ollamaSemaphore.availablePermits());
    }

    @Test
    void streamTimeoutBeforeFirstChunkFallsBackAndReleasesSemaphore() {
        FakeStep first = FakeStep.hanging(ChatProvider.OLLAMA, "ollama");
        FakeStep second = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Secours");
        Semaphore ollamaSemaphore = new Semaphore(1);
        Map<ChatProvider, Duration> shortTimeouts = Map.of(
                ChatProvider.GROQ, Duration.ofSeconds(1),
                ChatProvider.GEMINI, Duration.ofSeconds(1),
                ChatProvider.OLLAMA, Duration.ofMillis(50));

        List<ChatStreamPart> parts = gateway(List.of(first, second), ollamaSemaphore, shortTimeouts)
                .stream("system", List.of(), "Bonjour").collectList().block(BLOCK_TIMEOUT);

        assertEquals("Secours", joinedDeltas(parts));
        assertEquals(1, ollamaSemaphore.availablePermits());
    }

    @Test
    void cancelledStreamReleasesSemaphore() throws InterruptedException {
        FakeStep first = FakeStep.hanging(ChatProvider.OLLAMA, "ollama");
        Semaphore ollamaSemaphore = new Semaphore(1);
        AssistantChatGateway gateway = gateway(List.of(first), ollamaSemaphore, STREAM_TIMEOUTS);

        Disposable subscription = gateway.stream("system", List.of(), "Bonjour").subscribe();
        assertTrue(first.subscribed.await(BLOCK_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
        subscription.dispose();

        assertTrue(ollamaSemaphore.tryAcquire(BLOCK_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
        ollamaSemaphore.release();
    }

    @Test
    void streamRateLimitFromWebClientPausesStep() {
        FakeStep first = FakeStep.success(ChatProvider.GROQ, "groq:model-a", "Réponse");
        first.failureSupplier = () -> webClientRateLimited("30");
        FakeStep second = FakeStep.success(ChatProvider.OLLAMA, "ollama", "Secours");
        AssistantChatGateway gateway = gateway(List.of(first, second), new MutableClock());

        assertEquals("Secours", joinedDeltas(
                gateway.stream("system", List.of(), "q1").collectList().block(BLOCK_TIMEOUT)));
        assertEquals("Secours", joinedDeltas(
                gateway.stream("system", List.of(), "q2").collectList().block(BLOCK_TIMEOUT)));

        assertEquals(1, first.calls.get());
        assertEquals(2, second.calls.get());
    }

    private static String joinedDeltas(List<ChatStreamPart> parts) {
        StringBuilder text = new StringBuilder();
        for (ChatStreamPart part : parts) {
            if (part instanceof ChatStreamPart.Delta delta) {
                text.append(delta.text());
            }
        }
        return text.toString();
    }

    private static AssistantChatGateway gateway(List<ChatStep> steps, Clock clock) {
        return new AssistantChatGateway(
                steps,
                Map.of(
                        ChatProvider.GROQ, new Semaphore(4),
                        ChatProvider.GEMINI, new Semaphore(4),
                        ChatProvider.OLLAMA, new Semaphore(4)),
                STREAM_TIMEOUTS,
                WAIT,
                COOLDOWN,
                clock);
    }

    private static AssistantChatGateway gateway(
            List<ChatStep> steps, Semaphore ollamaSemaphore, Map<ChatProvider, Duration> streamTimeouts) {
        return new AssistantChatGateway(
                steps,
                Map.of(
                        ChatProvider.GROQ, new Semaphore(4),
                        ChatProvider.GEMINI, new Semaphore(4),
                        ChatProvider.OLLAMA, ollamaSemaphore),
                streamTimeouts,
                WAIT,
                COOLDOWN,
                new MutableClock());
    }

    private static WebClientResponseException webClientRateLimited(String retryAfterSeconds) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, retryAfterSeconds);
        return WebClientResponseException.create(429, "too many requests",
                headers, new byte[0], StandardCharsets.UTF_8);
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
        private final String rotationGroup;
        private final String reply;
        private java.util.function.Supplier<RuntimeException> failureSupplier;
        private RuntimeException midStreamFailure;
        private boolean hanging;
        private final AtomicInteger calls = new AtomicInteger();
        private final CountDownLatch subscribed = new CountDownLatch(1);

        private FakeStep(ChatProvider provider, String label, String rotationGroup, String reply) {
            this.provider = provider;
            this.label = label;
            this.rotationGroup = rotationGroup;
            this.reply = reply;
        }

        static FakeStep success(ChatProvider provider, String label, String reply) {
            return new FakeStep(provider, label, label, reply);
        }

        static FakeStep successInGroup(ChatProvider provider, String label, String rotationGroup, String reply) {
            return new FakeStep(provider, label, rotationGroup, reply);
        }

        static FakeStep failing(ChatProvider provider, String label,
                                java.util.function.Supplier<RuntimeException> failureSupplier) {
            FakeStep step = new FakeStep(provider, label, label, null);
            step.failureSupplier = failureSupplier;
            return step;
        }

        static FakeStep hanging(ChatProvider provider, String label) {
            FakeStep step = new FakeStep(provider, label, label, null);
            step.hanging = true;
            return step;
        }

        static FakeStep failingInGroup(ChatProvider provider, String label, String rotationGroup,
                                       java.util.function.Supplier<RuntimeException> failureSupplier) {
            FakeStep step = new FakeStep(provider, label, rotationGroup, null);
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
        public String rotationGroup() {
            return rotationGroup;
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

        @Override
        public Flux<String> stream(String systemPrompt, List<Message> history, String userMessage) {
            calls.incrementAndGet();
            subscribed.countDown();
            if (hanging) {
                return Flux.never();
            }
            RuntimeException exception = failureSupplier == null ? null : failureSupplier.get();
            if (exception != null) {
                return Flux.error(exception);
            }
            Flux<String> chunks = Flux.fromArray(reply.split("(?<= )"));
            return midStreamFailure == null ? chunks : chunks.take(1).concatWith(Flux.error(midStreamFailure));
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
