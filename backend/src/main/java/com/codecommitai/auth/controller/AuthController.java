package com.codecommitai.auth.controller;

import com.codecommitai.auth.dto.LoginRequest;
import com.codecommitai.auth.dto.LoginResponse;
import com.codecommitai.auth.dto.RegisterRequest;
import com.codecommitai.auth.dto.UserResponse;
import com.codecommitai.auth.security.BearerAccount;
import com.codecommitai.auth.service.AuthService;
import com.codecommitai.auth.service.AuthenticationService;
import com.codecommitai.auth.service.JwtService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthenticationService authenticationService;
    private final JwtService jwtService;

    public AuthController(AuthService authService, AuthenticationService authenticationService, JwtService jwtService) {
        this.authService = authService;
        this.authenticationService = authenticationService;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        var user = authenticationService.authenticate(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jwtService.issue(user));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal BearerAccount account) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(account.user());
    }
}
