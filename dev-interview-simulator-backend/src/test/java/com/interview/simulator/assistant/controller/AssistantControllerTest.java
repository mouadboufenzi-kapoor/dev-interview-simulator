package com.interview.simulator.assistant.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.service.AssistantRateLimiter;
import com.interview.simulator.assistant.service.AssistantService;
import com.interview.simulator.auth.service.JwtAuthenticationFilter;
import com.interview.simulator.auth.service.JwtService;
import com.interview.simulator.config.SecurityConfig;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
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
    private AssistantRateLimiter rateLimiter;

    @MockitoBean
    private ClientIpResolver clientIpResolver;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void rejectsEmptyMessage() throws Exception {
        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(assistantService);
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
    }

    @Test
    void rejectsTooLongMessage() throws Exception {
        String longMessage = "a".repeat(501);
        given(assistantService.reply(longMessage, null))
                .willThrow(new ApiException(HttpStatus.BAD_REQUEST,
                        "Le message dépasse la longueur maximale autorisée."));

        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + longMessage + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void isAccessibleWithoutTokenAndReturnsConversationId() throws Exception {
        String conversationId = "22222222-2222-2222-2222-222222222222";
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        given(assistantService.reply("Bonjour", null))
                .willReturn(new AssistantChatResponse("Salut !", conversationId));

        mockMvc.perform(post("/api/assistant/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Bonjour\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Salut !"))
                .andExpect(jsonPath("$.conversationId").value(conversationId));
    }
}
