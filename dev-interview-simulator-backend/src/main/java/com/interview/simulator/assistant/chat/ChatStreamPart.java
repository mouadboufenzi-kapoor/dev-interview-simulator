package com.interview.simulator.assistant.chat;

public sealed interface ChatStreamPart {

    record Delta(String text) implements ChatStreamPart {
    }

    record Completed(String step, int fallbackCount) implements ChatStreamPart {
    }
}
