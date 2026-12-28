package com.claimflow.ai.service;

import com.claimflow.ai.dto.ReceiptExtraction;
import java.io.IOException;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReceiptExtractionService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptExtractionService.class);
    private static final Set<String> ALLOWED_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

    private final ChatClient chatClient;
    private final String visionModel;

    public ReceiptExtractionService(
            ChatClient chatClient,
            @Value("${claimflow.ai.vision-model:gemma3:4b}") String visionModel) {
        this.chatClient = chatClient;
        this.visionModel = visionModel;
    }

    public ReceiptExtraction extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please attach a receipt image (PNG, JPG, or WEBP).");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_TYPES.contains(contentType.toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported file type. Upload PNG, JPG, or WEBP.");
        }

        try {
            MimeType mimeType = MimeTypeUtils.parseMimeType(contentType);
            ByteArrayResource imageResource = new ByteArrayResource(file.getBytes());

            UserMessage userMessage = UserMessage.builder()
                    .text("""
                            Extract the receipt details from this image.
                            - vendorName: merchant or business name
                            - amountInr: final total amount paid as a number (strip currency symbols/commas)
                            - category: choose ONE of MEALS, TRAVEL, HOTEL, WIFI, WFH, LEARNING, COMMUTE, WELLNESS
                            - expenseDate: date shown on receipt (or "Unknown")
                            - summary: concise 1-line description including any notable items (e.g., alcohol, OTT add-ons, hotel nights)
                            """)
                    .media(new Media(mimeType, imageResource))
                    .build();

            ReceiptExtraction extracted = chatClient.prompt()
                    .messages(userMessage)
                    .options(ChatOptions.builder()
                            .model(visionModel)
                            .temperature(0.0))
                    .call()
                    .entity(ReceiptExtraction.class);

            if (extracted == null || extracted.amountInr() <= 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Could not read a valid total amount from this receipt image.");
            }

            log.info("Extracted receipt via {}: vendor={}, amount=₹{}, category={}",
                    visionModel, extracted.vendorName(), extracted.amountInr(), extracted.category());
            return extracted;

        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read uploaded file.");
        }
    }
}