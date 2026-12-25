package com.interview.simulator.assistant.controller;

import com.interview.simulator.assistant.config.AssistantChatProperties;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.io.UncheckedIOException;

@Component
public class AssistantStreamResponder {

    private static final Logger log = LoggerFactory.getLogger(AssistantStreamResponder.class);
    private static final String NO_CACHE = "no-cache";
    private static final String PROXY_BUFFERING_HEADER = "X-Accel-Buffering";
    private static final String PROXY_BUFFERING_DISABLED = "no";

    private final long timeoutMillis;

    public AssistantStreamResponder(AssistantChatProperties properties) {
        this.timeoutMillis = properties.getStreamTimeout().toMillis();
    }

    public SseEmitter open(Flux<AssistantStreamEvent> events, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, NO_CACHE);
        response.setHeader(PROXY_BUFFERING_HEADER, PROXY_BUFFERING_DISABLED);
        SseEmitter emitter = new SseEmitter(timeoutMillis);
        Disposable.Swap subscription = Disposables.swap();
        emitter.onCompletion(subscription::dispose);
        emitter.onTimeout(subscription::dispose);
        emitter.onError(error -> subscription.dispose());
        subscription.update(events.subscribe(
                event -> send(emitter, event),
                error -> fail(emitter, error),
                emitter::complete));
        return emitter;
    }

    private void send(SseEmitter emitter, AssistantStreamEvent event) {
        try {
            emitter.send(SseEmitter.event().name(event.eventName()).data(event, MediaType.APPLICATION_JSON));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private void fail(SseEmitter emitter, Throwable error) {
        log.debug("Assistant stream closed early ({})", error.getClass().getSimpleName());
        emitter.completeWithError(error);
    }
}
