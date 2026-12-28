package com.interview.simulator.admin.assistant.controller;

import com.interview.simulator.admin.assistant.dto.AssistantMessageSample;
import com.interview.simulator.admin.assistant.dto.AssistantStatsResponse;
import com.interview.simulator.admin.assistant.service.AdminAssistantMessagesService;
import com.interview.simulator.admin.assistant.service.AdminAssistantStatsService;
import com.interview.simulator.auth.service.JwtAuthenticationFilter;
import com.interview.simulator.auth.service.JwtService;
import com.interview.simulator.config.SecurityConfig;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAssistantStatsController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class AdminAssistantStatsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminAssistantStatsService statsService;

    @MockitoBean
    private AdminAssistantMessagesService messagesService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void rejectsUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/api/admin/assistant/stats"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(statsService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsNonAdminUsers() throws Exception {
        mockMvc.perform(get("/api/admin/assistant/stats"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(statsService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsInvalidDaysValue() throws Exception {
        mockMvc.perform(get("/api/admin/assistant/stats").param("days", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(statsService);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsStatsForAdmin() throws Exception {
        when(statsService.getStats(7)).thenReturn(sampleStats());

        mockMvc.perform(get("/api/admin/assistant/stats").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.opens").value(12))
                .andExpect(jsonPath("$.uniqueVisitors").value(5))
                .andExpect(jsonPath("$.messages").value(40))
                .andExpect(jsonPath("$.conversations").value(10))
                .andExpect(jsonPath("$.messagesPerConversation").value(4.0))
                .andExpect(jsonPath("$.openToMessageRate").value(50.0))
                .andExpect(jsonPath("$.quickReplyClicks").value(3))
                .andExpect(jsonPath("$.introTalkClicks").value(2))
                .andExpect(jsonPath("$.outcomes.ANSWERED").value(35))
                .andExpect(jsonPath("$.chatSteps['groq:openai/gpt-oss-20b']").value(20))
                .andExpect(jsonPath("$.fallbackRate").value(10.0))
                .andExpect(jsonPath("$.latencyMedianMs").value(420.0))
                .andExpect(jsonPath("$.latencyP95Ms").value(1200.0))
                .andExpect(jsonPath("$.authenticatedShare").value(25.0))
                .andExpect(jsonPath("$.daily[0].date").value("2026-06-01"))
                .andExpect(jsonPath("$.daily[0].messages").value(4));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void returnsRecentMessagesForAdmin() throws Exception {
        when(messagesService.recent("debrief", 20)).thenReturn(List.of(
                new AssistantMessageSample(LocalDateTime.of(2026, 12, 27, 19, 58), true, null, "Non, tu ne passerais pas.")));

        mockMvc.perform(get("/api/admin/assistant/messages").param("kind", "debrief").param("limit", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].debrief").value(true))
                .andExpect(jsonPath("$[0].reply").value("Non, tu ne passerais pas."));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsUnknownMessageKind() throws Exception {
        mockMvc.perform(get("/api/admin/assistant/messages").param("kind", "secret"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(messagesService);
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsMessagesForNonAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/assistant/messages"))
                .andExpect(status().isForbidden());
    }

    private AssistantStatsResponse sampleStats() {
        Map<String, Long> outcomes = new LinkedHashMap<>();
        outcomes.put("ANSWERED", 35L);
        outcomes.put("UNAVAILABLE", 2L);
        Map<String, Long> chatSteps = new LinkedHashMap<>();
        chatSteps.put("groq:openai/gpt-oss-20b", 20L);
        chatSteps.put("ollama", 15L);
        return new AssistantStatsResponse(
                12,
                5,
                40,
                10,
                4.0,
                50.0,
                3,
                2,
                outcomes,
                chatSteps,
                10.0,
                420.0,
                1200.0,
                25.0,
                List.of(new com.interview.simulator.admin.assistant.dto.AssistantDailyStats(
                        "2026-06-01", 4, 1, 2)));
    }
}
