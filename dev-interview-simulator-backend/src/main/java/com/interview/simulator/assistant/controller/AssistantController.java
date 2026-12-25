package com.interview.simulator.assistant.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.assistant.dto.AssistantChatRequest;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.dto.AssistantDebriefRequest;
import com.interview.simulator.assistant.dto.AssistantQuotaResponse;
import com.interview.simulator.assistant.service.AssistantDebriefService;
import com.interview.simulator.assistant.service.AssistantQuotaService;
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
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private static final String MESSAGE_FIELD = "message";

    private final AssistantService assistantService;
    private final AssistantDebriefService debriefService;
    private final AssistantStreamResponder streamResponder;
    private final AssistantRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final AssistantUsageRecorder usageRecorder;
    private final UserResolver userResolver;
    private final GlobalExceptionHandler globalExceptionHandler;
    private final AssistantQuotaService quotaService;

    public AssistantController(
            AssistantService assistantService,
            AssistantDebriefService debriefService,
            AssistantStreamResponder streamResponder,
            AssistantRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            AssistantUsageRecorder usageRecorder,
            UserResolver userResolver,
            GlobalExceptionHandler globalExceptionHandler,
            AssistantQuotaService quotaService) {
        this.assistantService = assistantService;
        this.debriefService = debriefService;
        this.streamResponder = streamResponder;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.usageRecorder = usageRecorder;
        this.userResolver = userResolver;
        this.globalExceptionHandler = globalExceptionHandler;
        this.quotaService = quotaService;
    }

    @GetMapping("/quota")
    public AssistantQuotaResponse quota(
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
            HttpServletRequest httpRequest) {
        String clientAddress = clientIpResolver.resolve(httpRequest);
        Long userId = userResolver.currentAuthenticatedOrNull().map(user -> user.getId()).orElse(null);
        return new AssistantQuotaResponse(
                quotaService.checkDebrief(guestId, clientAddress, userId) == AssistantQuotaService.QuotaStatus.ALLOWED,
                quotaService.checkChat(guestId, clientAddress, userId) == AssistantQuotaService.QuotaStatus.ALLOWED);
    }

    @PostMapping("/chat")
    public AssistantChatResponse chat(
            @Valid @RequestBody AssistantChatRequest request,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
            HttpServletRequest httpRequest) {
        checkClientRate(request, httpRequest);
        return assistantService.reply(
                request.message(), request.conversationId(), guestId,
                clientIpResolver.resolve(httpRequest));
    }

    @PostMapping("/chat/stream")
    public SseEmitter chatStream(
            @Valid @RequestBody AssistantChatRequest request,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        checkClientRate(request, httpRequest);
        return streamResponder.open(
                assistantService.stream(
                        request.message(), request.conversationId(), guestId,
                        clientIpResolver.resolve(httpRequest)),
                httpResponse);
    }

    @PostMapping("/debrief")
    public SseEmitter debrief(
            @Valid @RequestBody AssistantDebriefRequest request,
            @RequestHeader(value = "X-Guest-Access-Token", required = false) String guestAccessToken,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String clientAddress = clientIpResolver.resolve(httpRequest);
        return streamResponder.open(
                debriefService.stream(
                        request.simulationId(),
                        request.conversationId(),
                        guestAccessToken,
                        guestId,
                        clientAddress,
                        request.estimatedLevel(),
                        request.nextPlacementLevel()),
                httpResponse);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRequest(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        recordRejected(messageValue(exception), AssistantUsageOutcome.INVALID);
        return globalExceptionHandler.handleValidationException(exception, request);
    }

    private String messageValue(MethodArgumentNotValidException exception) {
        if (exception.getBindingResult().getFieldErrors(MESSAGE_FIELD).isEmpty()) {
            return null;
        }
        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            if (MESSAGE_FIELD.equals(error.getField()) && error.getRejectedValue() instanceof String value) {
                return value;
            }
        }
        Object value = exception.getBindingResult().getFieldValue(MESSAGE_FIELD);
        return value instanceof String message ? message : null;
    }

    private void checkClientRate(AssistantChatRequest request, HttpServletRequest httpRequest) {
        String clientAddress = clientIpResolver.resolve(httpRequest);
        try {
            rateLimiter.check(clientAddress);
        } catch (RateLimitExceededException exception) {
            recordRejected(request.message(), AssistantUsageOutcome.RATE_LIMITED_IP);
            throw exception;
        }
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
