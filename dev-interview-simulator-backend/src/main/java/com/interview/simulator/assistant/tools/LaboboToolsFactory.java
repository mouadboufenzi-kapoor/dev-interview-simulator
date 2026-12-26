package com.interview.simulator.assistant.tools;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LaboboToolsFactory {

    private final LaboboToolData data;
    private final boolean enabled;

    public LaboboToolsFactory(
            LaboboToolData data,
            @Value("${app.assistant.tools.enabled:true}") boolean enabled) {
        this.data = data;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public LaboboTools create(Long userId) {
        return new LaboboTools(data, userId);
    }
}
