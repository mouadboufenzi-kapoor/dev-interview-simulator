package com.interview.simulator.assistant.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.dto.PlacementLevel;
import com.interview.simulator.assistant.service.AssistantDebriefService;
import com.interview.simulator.assistant.service.AssistantRateLimiter;
import com.interview.simulator.assistant.service.AssistantService;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.auth.service.JwtAuthenticationFilter;
import com.interview.simulator.auth.service.JwtService;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.config.SecurityConfig;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.user.repository.UserRepository;
import com.interview.simulator.user.service.UserResolver;
import com.interview.simulator.assistant.service.AssistantQuotaService;
import org.mockito.ArgumentCaptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AssistantController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class AssistantControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AssistantService assistantService;

    @MockitoBean
    private AssistantDebriefService assistantDebriefService;

    @MockitoBean
    private AssistantStreamResponder streamResponder;

    @MockitoBean
    private AssistantRateLimiter rateLimiter;

    @MockitoBean
    private ClientIpResolver clientIpResolver;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AssistantUsageRecorder usageRecorder;

    @MockitoBean
    private UserResolver userResolver;

    @MockitoBean
    private AssistantQuotaService quotaService;

    @Test
    void quotaReportsWhatTheGuestCanStillUse() throws Exception {
        String guestId = "3f2b8c1e-6d4a-4b7e-9c2f-1a2b3c4d5e6f";
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.9");
        given(userResolver.currentAuthenticatedOrNull()).willReturn(java.util.Optional.empty());
        given(quotaService.checkDebrief(guestId, "203.0.113.9", null))
                .willReturn(AssistantQuotaService.QuotaStatus.GUEST_LIMIT);
        given(quotaService.checkChat(guestId, "203.0.113.9", null))
                .willReturn(AssistantQuotaService.QuotaStatus.ALLOWED);

        mockMvc.perform(get("/api/assistant/quota").header("X-Guest-Id", guestId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.debriefAvailable").value(false))
                .andExpect(jsonPath("$.chatAvailable").value(true));
    }

    @Test
    void streamRejectsEmptyMessageWithJsonError() throws Exception {
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(assistantService, streamResponder);
        assertEquals(AssistantUsageOutcome.INVALID, lastRecordedEntry().outcome());
    }

    @Test
    void streamRejectsClientOverIpLimitBeforeOpeningStream() throws Exception {
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.9");
        doThrow(new RateLimitExceededException(30, "Trop de messages."))
                .when(rateLimiter).check("203.0.113.9");

        mockMvc.perform(post("/api/assistant/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isTooManyRequests());

        verifyNoInteractions(assistantService, streamResponder);
        assertEquals(AssistantUsageOutcome.RATE_LIMITED_IP, lastRecordedEntry().outcome());
    }

    @Test
    void rejectsEmptyMessage() throws Exception {
        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(assistantService);
        assertEquals(AssistantUsageOutcome.INVALID, lastRecordedEntry().outcome());
    }

    @Test
    void rejectsMalformedConversationId() throws Exception {
        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\",\"conversationId\":\"pas-un-uuid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.conversationId")
                        .value("L'identifiant de conversation est invalide."));

        verifyNoInteractions(assistantService);
        assertEquals(AssistantUsageOutcome.INVALID, lastRecordedEntry().outcome());
    }

    @Test
    void rejectsTooLongMessage() throws Exception {
        String longMessage = "a".repeat(501);
        given(assistantService.reply(longMessage, null, null, null))
                .willThrow(new ApiException(HttpStatus.BAD_REQUEST,
                        "Le message dépasse la longueur maximale autorisée."));

        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + longMessage + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void recordsRateLimitedIpWithoutCallingAssistant() throws Exception {
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        doThrow(new RateLimitExceededException(30, "Trop de messages."))
                .when(rateLimiter).check("203.0.113.7");

        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isTooManyRequests());

        AssistantUsageEntry entry = lastRecordedEntry();
        assertEquals(AssistantUsageOutcome.RATE_LIMITED_IP, entry.outcome());
        assertEquals("Bonjour".length(), entry.messageLength());
        verifyNoInteractions(assistantService);
    }

    @Test
    void debriefStreamsSseAndForwardsGuestHeader() throws Exception {
        String conversationId = "22222222-2222-2222-2222-222222222222";
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        given(assistantDebriefService.stream(
                42L, conversationId, "guest-token", "guest-1", "203.0.113.7",
                PlacementLevel.INTERMEDIATE, DifficultyLevel.ADVANCED))
                .willReturn(Flux.just(
                        new AssistantStreamEvent.Start(conversationId),
                        new AssistantStreamEvent.Done("Constat honnête.", conversationId)));
        given(streamResponder.open(any(), any(HttpServletResponse.class))).willReturn(new SseEmitter());

        mockMvc.perform(post("/api/assistant/debrief")
                        .header("X-Guest-Access-Token", "guest-token")
                        .header("X-Guest-Id", "guest-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"simulationId\":42,\"conversationId\":\"" + conversationId
                                + "\",\"estimatedLevel\":\"INTERMEDIATE\","
                                + "\"nextPlacementLevel\":\"ADVANCED\"}"))
                .andExpect(status().isOk());

        verify(assistantDebriefService).stream(
                42L, conversationId, "guest-token", "guest-1", "203.0.113.7",
                PlacementLevel.INTERMEDIATE, DifficultyLevel.ADVANCED);
        verify(streamResponder).open(any(), any(HttpServletResponse.class));
    }

    @Test
    void debriefReturnsConflictJsonBeforeOpeningStream() throws Exception {
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        given(assistantDebriefService.stream(42L, null, null, null, "203.0.113.7", null, null))
                .willThrow(new ApiException(HttpStatus.CONFLICT,
                        "Le débrief n'est disponible que pour une simulation terminée."));

        mockMvc.perform(post("/api/assistant/debrief")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"simulationId\":42}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        verifyNoInteractions(streamResponder);
    }

    @Test
    void debriefRejectsInvalidEstimatedLevelWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/assistant/debrief")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"simulationId\":42,\"estimatedLevel\":\"EXPERT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(assistantDebriefService, streamResponder);
    }

    @Test
    void debriefRejectsInvalidNextPlacementLevelWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/assistant/debrief")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"simulationId\":42,\"nextPlacementLevel\":\"EXPERT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(assistantDebriefService, streamResponder);
    }

    private AssistantUsageEntry lastRecordedEntry() {
        ArgumentCaptor<AssistantUsageEntry> captor = ArgumentCaptor.forClass(AssistantUsageEntry.class);
        verify(usageRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void isAccessibleWithoutTokenAndReturnsConversationId() throws Exception {
        String conversationId = "22222222-2222-2222-2222-222222222222";
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        given(assistantService.reply("Bonjour", null, null, "203.0.113.7"))
                .willReturn(new AssistantChatResponse("Salut !", conversationId));

        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Salut !"))
                .andExpect(jsonPath("$.conversationId").value(conversationId));
    }

    @Test
    void chatStreamForwardsGuestIdAndClientAddress() throws Exception {
        String conversationId = "22222222-2222-2222-2222-222222222222";
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        given(assistantService.stream("Bonjour", null, "guest-1", "203.0.113.7"))
                .willReturn(Flux.just(
                        new AssistantStreamEvent.Start(conversationId),
                        new AssistantStreamEvent.Done("Salut !", conversationId)));
        given(streamResponder.open(any(), any(HttpServletResponse.class))).willReturn(new SseEmitter());

        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("X-Guest-Id", "guest-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isOk());

        verify(assistantService).stream("Bonjour", null, "guest-1", "203.0.113.7");
        verify(streamResponder).open(any(), any(HttpServletResponse.class));
    }
}
