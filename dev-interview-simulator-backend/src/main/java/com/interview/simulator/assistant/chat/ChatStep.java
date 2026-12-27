package com.interview.simulator.assistant.chat;

import org.springframework.ai.chat.messages.Message;
import reactor.core.publisher.Flux;

import java.util.List;

public interface ChatStep {

    ChatProvider provider();

    String label();

    default String rotationGroup() {
        return label();
    }

    String call(String systemPrompt, List<Message> history, String userMessage);

    Flux<String> stream(String systemPrompt, List<Message> history, String userMessage);

    default Flux<String> stream(String systemPrompt, List<Message> history, String userMessage,
                                List<Object> tools) {
        return stream(systemPrompt, history, userMessage);
    }
}
