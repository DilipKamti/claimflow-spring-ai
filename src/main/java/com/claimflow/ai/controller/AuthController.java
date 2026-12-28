package com.claimflow.ai.controller;

import com.claimflow.ai.dto.AuthUserResponse;
import com.claimflow.ai.dto.DirectoryEntry;
import com.claimflow.ai.dto.LoginRequest;
import com.claimflow.ai.model.Employee;
import com.claimflow.ai.service.AuthService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthUserResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.email(), request.password());
    }

    @GetMapping("/me")
    public AuthUserResponse me(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Employee user = authService.requireUser(token);
        return authService.toResponse(token, user);
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        authService.logout(token);
        return Map.of("status", "logged_out");
    }

    @GetMapping("/directory")
    public List<DirectoryEntry> directory() {
        return authService.listDirectory();
    }
}
