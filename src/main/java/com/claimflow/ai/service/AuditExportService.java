package com.claimflow.ai.service;

import com.claimflow.ai.model.ExpenseClaim;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AuditExportService {

    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public byte[] exportClaimsToCsv(List<ExpenseClaim> claims) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(
                "Claim ID,Employee ID,Employee Name,Category,Policy Code,Amount (INR),Status,Reviewed By,Decision Reason,Manager Comment,Created At,Reviewed At\r\n");

        for (ExpenseClaim c : claims) {
            sb.append(csvCell(c.getClaimId())).append(',')
                    .append(csvCell(c.getEmployeeId())).append(',')
                    .append(csvCell(c.getEmployeeName())).append(',')
                    .append(csvCell(c.getCategory())).append(',')
                    .append(csvCell(c.getPolicyReference())).append(',')
                    .append(String.format("%.2f", c.getAmountInr())).append(',')
                    .append(csvCell(c.getStatus())).append(',')
                    .append(csvCell(c.getReviewedBy())).append(',')
                    .append(csvCell(c.getDecisionReason())).append(',')
                    .append(csvCell(c.getManagerComment())).append(',')
                    .append(csvCell(c.getCreatedAt() == null ? "" : c.getCreatedAt().format(TS_FORMAT))).append(',')
                    .append(csvCell(c.getReviewedAt() == null ? "" : c.getReviewedAt().format(TS_FORMAT)))
                    .append("\r\n");
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String csvCell(String value) {
        if (value == null) {
            return "\"\"";
        }
        String sanitized = value.replace("\r", " ").replace("\n", " ");
        // Guard against spreadsheet formula injection
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@') {
                sanitized = "'" + sanitized;
            }
        }
        return "\"" + sanitized.replace("\"", "\"\"") + "\"";
    }
}