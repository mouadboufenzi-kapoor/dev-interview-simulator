package com.interview.simulator.assistant.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.assistant.dto.AssistantChatRequest;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.service.AssistantRateLimiter;
import com.interview.simulator.assistant.service.AssistantService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AssistantService assistantService;
    private final AssistantRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public AssistantController(
            AssistantService assistantService,
            AssistantRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver) {
        this.assistantService = assistantService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/chat")
    public AssistantChatResponse chat(
            @Valid @RequestBody AssistantChatRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(clientIpResolver.resolve(httpRequest));
        return new AssistantChatResponse(assistantService.reply(request.message()));
    }
}
