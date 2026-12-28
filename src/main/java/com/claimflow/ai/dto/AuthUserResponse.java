package com.claimflow.ai.dto;

public record AuthUserResponse(
        String token,
        String employeeId,
        String fullName,
        String email,
        String role,
        String managerId,
        String department,
        String roleTitle
) {}
