package com.interview.simulator.assistant.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class ChatClientStep implements ChatStep {

    private static final String LENGTH_FINISH_REASON = "length";

    private final ChatProvider provider;
    private final String label;
    private final String rotationGroup;
    private final ChatClient chatClient;
    private final boolean failOnTruncation;

    public ChatClientStep(ChatProvider provider, String label, ChatClient chatClient) {
        this(provider, label, label, chatClient, false);
    }

    public ChatClientStep(ChatProvider provider, String label, String rotationGroup,
                          ChatClient chatClient) {
        this(provider, label, rotationGroup, chatClient, false);
    }

    public ChatClientStep(ChatProvider provider, String label, String rotationGroup,
                          ChatClient chatClient, boolean failOnTruncation) {
        this.provider = provider;
        this.label = label;
        this.rotationGroup = rotationGroup;
        this.chatClient = chatClient;
        this.failOnTruncation = failOnTruncation;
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
        String content = request(systemPrompt, history, userMessage, List.of()).call().content();
        return content == null ? "" : content;
    }

    @Override
    public Flux<String> stream(String systemPrompt, List<Message> history, String userMessage) {
        return stream(systemPrompt, history, userMessage, List.of());
    }

    @Override
    public Flux<String> stream(String systemPrompt, List<Message> history, String userMessage,
                               List<Object> tools) {
        if (!failOnTruncation) {
            return request(systemPrompt, history, userMessage, tools).stream().content();
        }
        AtomicBoolean truncated = new AtomicBoolean();
        return request(systemPrompt, history, userMessage, tools).stream().chatResponse()
                .flatMapIterable(response -> content(response, truncated))
                .concatWith(Flux.defer(() -> truncated.get()
                        ? Flux.error(new TruncatedReplyException())
                        : Flux.empty()));
    }

    private List<String> content(ChatResponse response, AtomicBoolean truncated) {
        if (response == null || response.getResults() == null) {
            return List.of();
        }
        List<String> parts = new ArrayList<>();
        for (Generation generation : response.getResults()) {
            if (generation == null) {
                continue;
            }
            if (generation.getMetadata() != null
                    && LENGTH_FINISH_REASON.equalsIgnoreCase(generation.getMetadata().getFinishReason())) {
                truncated.set(true);
            }
            String text = generation.getOutput() == null ? null : generation.getOutput().getText();
            if (text != null && !text.isEmpty()) {
                parts.add(text);
            }
        }
        return parts;
    }

    public static class TruncatedReplyException extends RuntimeException {

        public TruncatedReplyException() {
            super("La réponse du modèle a été tronquée.");
        }
    }

    private ChatClient.ChatClientRequestSpec request(
            String systemPrompt, List<Message> history, String userMessage, List<Object> tools) {
        ChatClient.ChatClientRequestSpec request = chatClient.prompt().system(systemPrompt);
        if (!history.isEmpty()) {
            request = request.messages(history);
        }
        if (tools != null && !tools.isEmpty()) {
            request = request.tools(tools.toArray());
        }
        return request.user(userMessage);
    }
}
