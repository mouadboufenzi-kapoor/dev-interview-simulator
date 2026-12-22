package com.interview.simulator.auth.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.auth.service.AuthRateLimiter;
import com.interview.simulator.auth.service.AuthService;
import com.interview.simulator.auth.service.JwtAuthenticationFilter;
import com.interview.simulator.auth.service.JwtService;
import com.interview.simulator.config.SecurityConfig;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AuthRateLimiter rateLimiter;

    @MockitoBean
    private ClientIpResolver clientIpResolver;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void loginReturns429WithRetryAfterWhenIpIsLimited() throws Exception {
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        willThrow(new RateLimitExceededException(60L, AuthRateLimiter.RATE_LIMIT_MESSAGE))
                .given(rateLimiter).check(anyString());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usernameOrEmail\":\"testuser\",\"password\":\"password123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.message")
                        .value("Trop de tentatives. Réessaie dans quelques minutes."));

        verify(rateLimiter).check("203.0.113.7");
        verifyNoInteractions(authService);
    }

    @Test
    void registerAndGoogleAreRateLimitedByIp() throws Exception {
        given(clientIpResolver.resolve(any(HttpServletRequest.class))).willReturn("203.0.113.7");
        willThrow(new RateLimitExceededException(60L, AuthRateLimiter.RATE_LIMIT_MESSAGE))
                .given(rateLimiter).check(anyString());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"newuser\",\"email\":\"new@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(post("/api/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"fake-token\"}"))
                .andExpect(status().isTooManyRequests());

        verifyNoInteractions(authService);
    }
}
