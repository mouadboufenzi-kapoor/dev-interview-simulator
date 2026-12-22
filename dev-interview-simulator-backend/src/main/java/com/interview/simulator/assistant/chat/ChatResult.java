package com.interview.simulator.assistant.chat;

public record ChatResult(String reply, String step, int fallbackCount) {
}
