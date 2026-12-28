package com.claimflow.ai.dto;

import jakarta.validation.constraints.NotBlank;

public record ManagerDecisionRequest(
        @NotBlank String action,
        String comment
) {}
