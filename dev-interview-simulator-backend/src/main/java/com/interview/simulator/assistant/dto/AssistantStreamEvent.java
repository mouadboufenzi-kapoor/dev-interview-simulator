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

    String ACTION_SIGNUP = "SIGNUP";

    record Done(String reply, String conversationId, String action, DebriefNextStep nextStep)
            implements AssistantStreamEvent {

        public Done(String reply, String conversationId, String action) {
            this(reply, conversationId, action, null);
        }

        public Done(String reply, String conversationId) {
            this(reply, conversationId, null, null);
        }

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
