package com.interview.simulator.assistant.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import reactor.core.publisher.Flux;

import java.util.List;

public class ChatClientStep implements ChatStep {

    private final ChatProvider provider;
    private final String label;
    private final String rotationGroup;
    private final ChatClient chatClient;

    public ChatClientStep(ChatProvider provider, String label, ChatClient chatClient) {
        this(provider, label, label, chatClient);
    }

    public ChatClientStep(ChatProvider provider, String label, String rotationGroup,
                          ChatClient chatClient) {
        this.provider = provider;
        this.label = label;
        this.rotationGroup = rotationGroup;
        this.chatClient = chatClient;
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
        String content = request(systemPrompt, history, userMessage).call().content();
        return content == null ? "" : content;
    }

    @Override
    public Flux<String> stream(String systemPrompt, List<Message> history, String userMessage) {
        return request(systemPrompt, history, userMessage).stream().content();
    }

    private ChatClient.ChatClientRequestSpec request(
            String systemPrompt, List<Message> history, String userMessage) {
        ChatClient.ChatClientRequestSpec request = chatClient.prompt().system(systemPrompt);
        if (!history.isEmpty()) {
            request = request.messages(history);
        }
        return request.user(userMessage);
    }
}
