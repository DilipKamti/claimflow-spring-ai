package com.claimflow.ai.dto;

public record ChatResponse(
        String sessionId,
        String routeMode,
        String reasoning,
        String reply,
        long latencyMs
) {}
