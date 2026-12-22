package com.interview.simulator.assistant.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.assistant.dto.AssistantChatRequest;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.service.AssistantRateLimiter;
import com.interview.simulator.assistant.service.AssistantService;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.exception.ApiErrorResponse;
import com.interview.simulator.exception.GlobalExceptionHandler;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.user.service.UserResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private static final String MESSAGE_FIELD = "message";

    private final AssistantService assistantService;
    private final AssistantRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final AssistantUsageRecorder usageRecorder;
    private final UserResolver userResolver;
    private final GlobalExceptionHandler globalExceptionHandler;

    public AssistantController(
            AssistantService assistantService,
            AssistantRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            AssistantUsageRecorder usageRecorder,
            UserResolver userResolver,
            GlobalExceptionHandler globalExceptionHandler) {
        this.assistantService = assistantService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.usageRecorder = usageRecorder;
        this.userResolver = userResolver;
        this.globalExceptionHandler = globalExceptionHandler;
    }

    @PostMapping("/chat")
    public AssistantChatResponse chat(
            @Valid @RequestBody AssistantChatRequest request,
            HttpServletRequest httpRequest) {
        String clientAddress = clientIpResolver.resolve(httpRequest);
        try {
            rateLimiter.check(clientAddress);
        } catch (RateLimitExceededException exception) {
            recordRejected(request.message(), AssistantUsageOutcome.RATE_LIMITED_IP);
            throw exception;
        }
        return assistantService.reply(request.message(), request.conversationId());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRequest(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        recordRejected(messageValue(exception), AssistantUsageOutcome.INVALID);
        return globalExceptionHandler.handleValidationException(exception, request);
    }

    private String messageValue(MethodArgumentNotValidException exception) {
        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            if (MESSAGE_FIELD.equals(error.getField()) && error.getRejectedValue() instanceof String value) {
                return value;
            }
        }
        Object value = exception.getBindingResult().getFieldValue(MESSAGE_FIELD);
        return value instanceof String message ? message : null;
    }

    private void recordRejected(String message, AssistantUsageOutcome outcome) {
        usageRecorder.record(new AssistantUsageEntry(
                LocalDateTime.now(),
                false,
                userResolver.currentAuthenticatedOrNull().isPresent(),
                outcome,
                null,
                0,
                0,
                message == null ? 0 : message.length()));
    }
}
