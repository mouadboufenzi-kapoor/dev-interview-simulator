package com.interview.simulator.assistant.dto;

public sealed interface AssistantStreamEvent {

    String eventName();

    record Start(String conversationId) implements AssistantStreamEvent {

        @Override
        public String eventName() {
            return "start";
        }
    }

    record Delta(String text) implements AssistantStreamEvent {

        @Override
        public String eventName() {
            return "delta";
        }
    }

    record Done(String reply, String conversationId) implements AssistantStreamEvent {

        @Override
        public String eventName() {
            return "done";
        }
    }

    record Failure(int status, String message) implements AssistantStreamEvent {

        @Override
        public String eventName() {
            return "error";
        }
    }
}
