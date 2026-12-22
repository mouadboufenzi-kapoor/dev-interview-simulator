package com.interview.simulator.assistant.chat;

import org.springframework.ai.chat.messages.Message;

import java.util.List;

public interface ChatStep {

    ChatProvider provider();

    String label();

    String call(String systemPrompt, List<Message> history, String userMessage);
}
