package com.interview.simulator.assistant.tools;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class LaboboToolsFactory {

    private final LaboboToolData data;
    private final LaboboFlashQuiz quiz;
    private final boolean enabled;

    public LaboboToolsFactory(
            LaboboToolData data,
            LaboboFlashQuiz quiz,
            @Value("${app.assistant.tools.enabled:true}") boolean enabled) {
        this.data = data;
        this.quiz = quiz;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public Optional<String> flashAnswer(String conversationId, String message) {
        if (!enabled || conversationId == null) {
            return Optional.empty();
        }
        return quiz.answerDirectly(conversationId, message);
    }

    public LaboboToolset create(Long userId, String conversationId) {
        LaboboToolSession session = new LaboboToolSession(userId, conversationId);
        List<Object> tools = new ArrayList<>();
        tools.add(new LaboboCatalogueTools(session, data));
        tools.add(new LaboboQuizTools(session, quiz));
        if (userId != null) {
            tools.add(new LaboboCoachTools(session, data));
        }
        return new LaboboToolset(session, List.copyOf(tools));
    }
}
