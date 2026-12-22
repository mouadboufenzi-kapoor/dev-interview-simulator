package com.interview.simulator.auth.controller;

import com.interview.simulator.analytics.service.ClientIpResolver;
import com.interview.simulator.auth.dto.AuthResponse;
import com.interview.simulator.auth.dto.GoogleLoginRequest;
import com.interview.simulator.auth.dto.LoginRequest;
import com.interview.simulator.auth.dto.RegisterRequest;
import com.interview.simulator.auth.service.AuthRateLimiter;
import com.interview.simulator.auth.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public AuthController(
            AuthService authService,
            AuthRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(clientIpResolver.resolve(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public AuthResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(clientIpResolver.resolve(httpRequest));
        return authService.login(request);
    }

    @PostMapping("/google")
    public AuthResponse googleLogin(
            @Valid @RequestBody GoogleLoginRequest request,
            HttpServletRequest httpRequest) {
        rateLimiter.check(clientIpResolver.resolve(httpRequest));
        return authService.googleLogin(request.idToken());
    }
}
