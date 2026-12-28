package com.claimflow.ai.dto;

public record DirectoryEntry(
        String employeeId,
        String fullName,
        String email,
        String role,
        String department,
        String managerId
) {}
