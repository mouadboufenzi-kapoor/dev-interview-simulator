package com.interview.simulator.assistant.chat;

import com.interview.simulator.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public class AssistantChatGateway {

    public static final String BUSY_MESSAGE = "L'assistant est très demandé, réessaie dans un instant.";
    public static final String UNAVAILABLE_MESSAGE = "L'assistant est momentanément indisponible.";

    private static final Logger log = LoggerFactory.getLogger(AssistantChatGateway.class);
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final List<StepGroup> groups;
    private final Map<ChatProvider, Semaphore> semaphores;
    private final Map<ChatProvider, Duration> streamTimeouts;
    private final Duration semaphoreWait;
    private final Duration defaultCooldown;
    private final Clock clock;

    public AssistantChatGateway(
            List<ChatStep> steps,
            Map<ChatProvider, Semaphore> semaphores,
            Map<ChatProvider, Duration> streamTimeouts,
            Duration semaphoreWait,
            Duration defaultCooldown,
            Clock clock) {
        this.groups = groupSteps(steps);
        this.semaphores = semaphores;
        this.streamTimeouts = streamTimeouts;
        this.semaphoreWait = semaphoreWait;
        this.defaultCooldown = defaultCooldown;
        this.clock = clock;
    }

    public Flux<ChatStreamPart> stream(String systemPrompt, List<Message> history, String userMessage) {
        return stream(systemPrompt, history, userMessage, List.of());
    }

    public Flux<ChatStreamPart> stream(String systemPrompt, List<Message> history, String userMessage,
                                       List<Object> tools) {
        StreamRequest request = new StreamRequest(systemPrompt, history, userMessage,
                tools == null ? List.of() : List.copyOf(tools), new ArrayList<>());
        return onElastic(() -> streamFromGroup(0, request));
    }

    private Flux<ChatStreamPart> streamFromGroup(int groupIndex, StreamRequest request) {
        if (groupIndex >= groups.size()) {
            log.warn("Assistant chat : toutes les étapes ont échoué ({})", String.join(" ; ", request.reasons()));
            return Flux.error(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE));
        }
        StepGroup group = groups.get(groupIndex);
        return streamFromStep(new StreamPosition(groupIndex, group.nextStart(), 0), request);
    }

    private Flux<ChatStreamPart> streamFromStep(StreamPosition position, StreamRequest request) {
        StepGroup group = groups.get(position.groupIndex());
        if (position.offset() >= group.size()) {
            return streamFromGroup(position.groupIndex() + 1, request);
        }
        StepState state = group.stateAt(position.start() + position.offset());
        if (state.paused(clock.instant())) {
            request.reasons().add(state.label() + " : en pause");
            return streamFromStep(position.next(), request);
        }
        Semaphore semaphore = semaphores.get(state.provider());
        if (!acquire(semaphore)) {
            log.warn("Assistant chat : fournisseur {} saturé", state.provider().key());
            return Flux.error(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, BUSY_MESSAGE));
        }
        AtomicBoolean started = new AtomicBoolean();
        long startNanos = System.nanoTime();
        return deltas(state, semaphore, started, request)
                .concatWith(Mono.fromSupplier(() -> completed(group, position, state, startNanos, request)))
                .onErrorResume(error -> started.get()
                        ? interrupted(state, error)
                        : fallBack(state, error, position, request));
    }

    private Flux<ChatStreamPart> deltas(
            StepState state, Semaphore semaphore, AtomicBoolean started, StreamRequest request) {
        AtomicBoolean released = new AtomicBoolean();
        Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                semaphore.release();
            }
        };
        Duration timeout = streamTimeouts.get(state.provider());
        return Flux.defer(() -> state.step().stream(
                        request.systemPrompt(), request.history(), request.userMessage(), request.tools()))
                .filter(text -> !text.isEmpty())
                .timeout(Mono.delay(timeout), text -> Mono.delay(timeout))
                .doOnNext(text -> started.set(true))
                .doOnTerminate(release)
                .doOnCancel(release)
                .<ChatStreamPart>map(ChatStreamPart.Delta::new);
    }

    private ChatStreamPart completed(
            StepGroup group, StreamPosition position, StepState state, long startNanos, StreamRequest request) {
        log.info("Assistant chat : étape {} utilisée en streaming en {} ms{}", state.label(),
                elapsedMillis(startNanos), formatReasons(request.reasons()));
        return new ChatStreamPart.Completed(group.label(), position.groupIndex());
    }

    private Flux<ChatStreamPart> interrupted(StepState state, Throwable error) {
        log.warn("Assistant chat : étape {} interrompue après le début de la réponse ({})",
                state.label(), classify(asRuntime(error)).describe());
        return Flux.error(error);
    }

    private Flux<ChatStreamPart> fallBack(
            StepState state, Throwable error, StreamPosition position, StreamRequest request) {
        request.reasons().add(state.label() + " : " + handleFailure(state, asRuntime(error)));
        return onElastic(() -> streamFromStep(position.next(), request));
    }

    private Flux<ChatStreamPart> onElastic(Supplier<Flux<ChatStreamPart>> supplier) {
        return Flux.defer(supplier).subscribeOn(Schedulers.boundedElastic());
    }

    private RuntimeException asRuntime(Throwable error) {
        return error instanceof RuntimeException runtime ? runtime : new IllegalStateException(error);
    }

    public ChatResult chat(String systemPrompt, List<Message> history, String userMessage) {
        List<String> reasons = new ArrayList<>();
        for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
            StepGroup group = groups.get(groupIndex);
            int start = group.nextStart();
            for (int offset = 0; offset < group.size(); offset++) {
                StepState state = group.stateAt(start + offset);
                String label = state.label();
                if (state.paused(clock.instant())) {
                    reasons.add(label + " : en pause");
                    continue;
                }
                Semaphore semaphore = semaphores.get(state.provider());
                if (!acquire(semaphore)) {
                    log.warn("Assistant chat : fournisseur {} saturé", state.provider().key());
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, BUSY_MESSAGE);
                }
                long startNanos = System.nanoTime();
                try {
                    String reply = state.step().call(systemPrompt, history, userMessage);
                    log.info("Assistant chat : étape {} utilisée en {} ms{}", label,
                            elapsedMillis(startNanos), formatReasons(reasons));
                    return new ChatResult(reply, group.label(), groupIndex);
                } catch (RuntimeException exception) {
                    reasons.add(state.label() + " : " + handleFailure(state, exception));
                } finally {
                    semaphore.release();
                }
            }
        }
        log.warn("Assistant chat : toutes les étapes ont échoué ({})", String.join(" ; ", reasons));
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }

    private static List<StepGroup> groupSteps(List<ChatStep> steps) {
        List<StepGroup> grouped = new ArrayList<>();
        for (ChatStep step : steps) {
            StepGroup last = grouped.isEmpty() ? null : grouped.get(grouped.size() - 1);
            if (last != null && last.matches(step.rotationGroup())) {
                last.add(new StepState(step));
                continue;
            }
            StepGroup group = new StepGroup(step.rotationGroup());
            group.add(new StepState(step));
            grouped.add(group);
        }
        return List.copyOf(grouped);
    }

    private String handleFailure(StepState state, RuntimeException exception) {
        StepError error = classify(exception);
        if (error.rateLimited()) {
            state.pauseUntil(clock.instant().plus(error.retryAfter()));
            log.info("Assistant chat : étape {} en pause {} s après HTTP 429",
                    state.label(), error.retryAfter().toSeconds());
            return "429 (pause " + error.retryAfter().toSeconds() + " s)";
        }
        if (error.auth()) {
            log.warn("Assistant chat : étape {} a refusé les identifiants (HTTP {})",
                    state.label(), error.status());
            return "authentification HTTP " + error.status();
        }
        return error.reason();
    }

    private String formatReasons(List<String> reasons) {
        return reasons.isEmpty() ? "" : " (bascules : " + String.join(" ; ", reasons) + ")";
    }

    private boolean acquire(Semaphore semaphore) {
        try {
            return semaphore.tryAcquire(semaphoreWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private StepError classify(RuntimeException exception) {
        Integer status = null;
        String retryAfterHeader = null;
        boolean timeout = false;
        boolean network = false;
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof RestClientResponseException response) {
                status = response.getStatusCode().value();
                retryAfterHeader = retryAfterHeader(response);
                break;
            }
            if (current instanceof WebClientResponseException response) {
                status = response.getStatusCode().value();
                retryAfterHeader = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
                break;
            }
            if (current instanceof SocketTimeoutException || current instanceof TimeoutException) {
                timeout = true;
            }
            if (current instanceof IOException || current instanceof WebClientRequestException) {
                network = true;
            }
        }
        if (status != null && status == TOO_MANY_REQUESTS) {
            return StepError.rateLimited(parseRetryAfter(retryAfterHeader));
        }
        if (status != null && (status == UNAUTHORIZED || status == FORBIDDEN)) {
            return StepError.auth(status);
        }
        if (timeout) {
            return StepError.other("délai dépassé");
        }
        if (status != null) {
            return StepError.other("HTTP " + status);
        }
        if (network || exception instanceof ResourceAccessException) {
            return StepError.other("erreur réseau");
        }
        return StepError.other("erreur " + exception.getClass().getSimpleName());
    }

    private String retryAfterHeader(RestClientResponseException response) {
        HttpHeaders headers = response.getResponseHeaders();
        return headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
    }

    private Duration parseRetryAfter(String header) {
        if (header == null || header.isBlank()) {
            return defaultCooldown;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            return Duration.ofSeconds(Math.max(0, seconds));
        } catch (NumberFormatException exception) {
            return defaultCooldown;
        }
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / NANOS_PER_MILLI;
    }

    private record StepError(boolean rateLimited, boolean auth, Integer status,
                             Duration retryAfter, String reason) {

        static StepError rateLimited(Duration retryAfter) {
            return new StepError(true, false, TOO_MANY_REQUESTS, retryAfter, null);
        }

        static StepError auth(int status) {
            return new StepError(false, true, status, null, null);
        }

        static StepError other(String reason) {
            return new StepError(false, false, null, null, reason);
        }

        String describe() {
            if (rateLimited || auth) {
                return "HTTP " + status;
            }
            return reason;
        }
    }

    private record StreamRequest(
            String systemPrompt, List<Message> history, String userMessage, List<Object> tools,
            List<String> reasons) {
    }

    private record StreamPosition(int groupIndex, int start, int offset) {

        StreamPosition next() {
            return new StreamPosition(groupIndex, start, offset + 1);
        }
    }

    private static final class StepGroup {

        private final String rotationGroup;
        private final List<StepState> states = new ArrayList<>();
        private final AtomicInteger cursor = new AtomicInteger();

        StepGroup(String rotationGroup) {
            this.rotationGroup = rotationGroup;
        }

        void add(StepState state) {
            states.add(state);
        }

        boolean matches(String candidate) {
            return rotationGroup.equals(candidate);
        }

        String label() {
            return rotationGroup;
        }

        int size() {
            return states.size();
        }

        int nextStart() {
            return Math.floorMod(cursor.getAndIncrement(), states.size());
        }

        StepState stateAt(int index) {
            return states.get(index % states.size());
        }
    }

    private static final class StepState {

        private final ChatStep step;
        private Instant pausedUntil = Instant.EPOCH;

        StepState(ChatStep step) {
            this.step = step;
        }

        ChatStep step() {
            return step;
        }

        ChatProvider provider() {
            return step.provider();
        }

        String label() {
            return step.label();
        }

        synchronized boolean paused(Instant now) {
            return now.isBefore(pausedUntil);
        }

        synchronized void pauseUntil(Instant until) {
            if (until.isAfter(pausedUntil)) {
                pausedUntil = until;
            }
        }
    }
}
