package com.claimflow.ai.dto;

public record ReceiptExtraction(
        String vendorName,
        double amountInr,
        String category, // MEALS, TRAVEL, HOTEL, WIFI, WFH, LEARNING, COMMUTE, WELLNESS
        String expenseDate,
        String summary) {
}
