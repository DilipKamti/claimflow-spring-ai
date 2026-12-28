package com.claimflow.ai.controller;

import com.claimflow.ai.config.DataSeeder;
import com.claimflow.ai.dto.ChatRequest;
import com.claimflow.ai.dto.ChatResponse;
import com.claimflow.ai.dto.ManagerDecisionRequest;
import com.claimflow.ai.model.Employee;
import com.claimflow.ai.model.ExpenseClaim;
import com.claimflow.ai.repository.EmployeeRepository;
import com.claimflow.ai.repository.ExpenseClaimRepository;
import com.claimflow.ai.service.AuditExportService;
import com.claimflow.ai.service.AuthService;
import com.claimflow.ai.service.ExpenseAgentService;
import com.claimflow.ai.service.ReceiptExtractionService;

import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ClaimFlowController {

        private final AuthService authService;
        private final ExpenseAgentService agentService;
        private final EmployeeRepository employeeRepository;
        private final ExpenseClaimRepository claimRepository;
        private final DataSeeder dataSeeder;
        private final ReceiptExtractionService receiptExtractionService;
        private final AuditExportService auditExportService;

        public ClaimFlowController(AuthService authService,
                        ExpenseAgentService agentService,
                        EmployeeRepository employeeRepository,
                        ExpenseClaimRepository claimRepository,
                        DataSeeder dataSeeder,
                        ReceiptExtractionService receiptExtractionService,
                        AuditExportService auditExportService) {
                this.authService = authService;
                this.agentService = agentService;
                this.employeeRepository = employeeRepository;
                this.claimRepository = claimRepository;
                this.dataSeeder = dataSeeder;
                this.receiptExtractionService = receiptExtractionService;
                this.auditExportService = auditExportService;
        }

        @PostMapping("/agent/chat")
        public ChatResponse chat(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @Valid @RequestBody ChatRequest request) {
                Employee currentUser = authService.requireUser(token);
                return agentService.handleMessage(currentUser, request);
        }

        @GetMapping("/employee/dashboard")
        public Map<String, Object> employeeDashboard(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
                Employee currentUser = authService.requireUser(token);
                List<ExpenseClaim> myClaims = claimRepository.findByEmployeeIdAndCreatedAtBetweenOrderByCreatedAtDesc(
                                currentUser.getEmployeeId(), toStart(from), toEnd(to));
                String managerName = currentUser.getManagerId() == null ? "—"
                                : employeeRepository.findById(currentUser.getManagerId())
                                                .map(Employee::getFullName)
                                                .orElse(currentUser.getManagerId());
                return Map.of("employee", currentUser, "managerName", managerName, "claims", myClaims);
        }

        @GetMapping("/approver/dashboard")
        public Map<String, Object> approverDashboard(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
                Employee approver = authService.requireApprover(token);
                List<Employee> myTeam = employeeRepository
                                .findByManagerIdOrderByEmployeeIdAsc(approver.getEmployeeId());
                List<ExpenseClaim> pending = claimRepository.findByManagerIdAndStatusOrderByCreatedAtDesc(
                                approver.getEmployeeId(), "PENDING_MANAGER");
                List<ExpenseClaim> teamClaims = claimRepository.findByManagerIdAndCreatedAtBetweenOrderByCreatedAtDesc(
                                approver.getEmployeeId(), toStart(from), toEnd(to));
                return Map.of("teamMembers", myTeam, "pendingClaims", pending, "teamClaims", teamClaims);
        }

        @PostMapping("/approver/claims/{claimId}/decision")
        @Transactional
        public ExpenseClaim decideClaim(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @PathVariable String claimId,
                        @Valid @RequestBody ManagerDecisionRequest request) {
                Employee approver = authService.requireApprover(token);
                ExpenseClaim claim = claimRepository.findById(claimId)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                                "Claim not found: " + claimId));

                if (!approver.getEmployeeId().equalsIgnoreCase(claim.getManagerId())) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                                        "You can only review claims from your direct reports");
                }
                if (!"PENDING_MANAGER".equalsIgnoreCase(claim.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                        "Only pending claims can be reviewed");
                }

                String action = request.action().trim().toUpperCase();
                String comment = (request.comment() != null && !request.comment().isBlank())
                                ? request.comment().trim()
                                : ("APPROVE".equals(action) ? "Approved after manager review."
                                                : "Declined by manager.");

                if ("APPROVE".equals(action)) {
                        claim.setStatus("APPROVED");
                        claim.setReviewedAt(LocalDateTime.now());
                        claim.setReviewedBy(approver.getFullName());
                        claim.setManagerComment(comment);
                        employeeRepository.findById(claim.getEmployeeId()).ifPresent(emp -> {
                                emp.setSpentThisMonthInr(emp.getSpentThisMonthInr() + claim.getAmountInr());
                                employeeRepository.save(emp);
                        });
                } else if ("REJECT".equals(action)) {
                        claim.setStatus("REJECTED");
                        claim.setReviewedAt(LocalDateTime.now());
                        claim.setReviewedBy(approver.getFullName());
                        claim.setManagerComment(comment);
                } else {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action must be APPROVE or REJECT");
                }

                return claimRepository.save(claim);
        }

        @GetMapping("/policies")
        public List<Map<String, String>> listPolicies() throws IOException {
                return List.of(
                                Map.of("code", "POL-001", "title", "Travel & Lodging Policy",
                                                "content",
                                                new ClassPathResource("policies/travel-and-lodging-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)),
                                Map.of("code", "POL-002", "title", "Meals & Disallowed Expenses",
                                                "content",
                                                new ClassPathResource("policies/meals-and-entertainment-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)),
                                Map.of("code", "POL-003", "title", "Home Wi-Fi & Mobile Telecom",
                                                "content",
                                                new ClassPathResource("policies/wifi-and-telecom-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)),
                                Map.of("code", "POL-004", "title", "WFH Equipment & Office Setup",
                                                "content",
                                                new ClassPathResource("policies/wfh-equipment-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)),
                                Map.of("code", "POL-005", "title", "Learning, Certifications & Software",
                                                "content",
                                                new ClassPathResource("policies/learning-and-certifications-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)),
                                Map.of("code", "POL-006", "title", "Commute, Late-Shift Cabs & Wellness",
                                                "content",
                                                new ClassPathResource("policies/commute-and-wellness-policy.md")
                                                                .getContentAsString(StandardCharsets.UTF_8)));
        }

        @PostMapping("/demo/reset")
        public Map<String, String> resetDemo(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
                authService.requireUser(token);
                dataSeeder.resetDemoData();
                return Map.of("status", "reset_complete");
        }

        @PostMapping("/employee/claims/{claimId}/withdraw")
        @Transactional
        public ExpenseClaim withdrawClaim(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @PathVariable String claimId,
                        @RequestBody(required = false) Map<String, String> body) {
                Employee currentUser = authService.requireUser(token);
                ExpenseClaim claim = claimRepository.findById(claimId)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                                "Claim not found: " + claimId));

                if (!currentUser.getEmployeeId().equalsIgnoreCase(claim.getEmployeeId())) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                                        "You can only withdraw your own expense claims");
                }
                if (!"PENDING_MANAGER".equalsIgnoreCase(claim.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                        "Only pending claims can be withdrawn (current status: " + claim.getStatus()
                                                        + ")");
                }

                String rawReason = (body != null) ? body.get("reason") : null;
                String reason = (rawReason != null && !rawReason.isBlank())
                                ? rawReason.trim()
                                : "Withdrawn by employee before manager review.";

                claim.setStatus("WITHDRAWN");
                claim.setReviewedBy(currentUser.getFullName());
                claim.setDecisionReason(reason);
                return claimRepository.save(claim);
        }

        @PostMapping(value = "/agent/receipt", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
        public ChatResponse submitReceipt(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @org.springframework.web.bind.annotation.RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                        @org.springframework.web.bind.annotation.RequestParam("sessionId") String sessionId,
                        @org.springframework.web.bind.annotation.RequestParam(value = "note", required = false) String note) {

                Employee currentUser = authService.requireUser(token);
                com.claimflow.ai.dto.ReceiptExtraction receipt = receiptExtractionService.extract(file);

                String composedPrompt = String.format(
                                "I uploaded a receipt from %s dated %s for ₹%.0f (Category: %s). Details: %s.%s Please check company policy and submit my expense claim.",
                                receipt.vendorName(),
                                receipt.expenseDate(),
                                receipt.amountInr(),
                                receipt.category(),
                                receipt.summary(),
                                (note != null && !note.isBlank()) ? " Employee note: " + note.trim() + "." : "");

                return agentService.handleMessage(currentUser, new ChatRequest(sessionId, composedPrompt));
        }

        @GetMapping("/approver/claims/export")
        public ResponseEntity<byte[]> exportTeamClaimsCsv(
                        @RequestHeader(value = "X-Auth-Token", required = false) String token,
                        @RequestParam(required = false) String status,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
                Employee approver = authService.requireApprover(token);
                LocalDateTime start = toStart(from);
                LocalDateTime end = toEnd(to);

                List<ExpenseClaim> claims = (status != null && !status.isBlank())
                                ? claimRepository.findByManagerIdAndStatusAndCreatedAtBetweenOrderByCreatedAtDesc(
                                                approver.getEmployeeId(), status.trim().toUpperCase(), start, end)
                                : claimRepository.findByManagerIdAndCreatedAtBetweenOrderByCreatedAtDesc(
                                                approver.getEmployeeId(), start, end);

                byte[] csvBytes = auditExportService.exportClaimsToCsv(claims);
                String rangeTag = (from != null || to != null)
                                ? (from != null ? from : "start") + "_to_" + (to != null ? to : "today")
                                : LocalDate.now().toString();
                String filename = "claimflow-audit-" + rangeTag + ".csv";

                return ResponseEntity.ok()
                                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                                .body(csvBytes);
        }

        private LocalDateTime toStart(LocalDate from) {
                return from != null ? from.atStartOfDay() : LocalDateTime.of(2000, 1, 1, 0, 0);
        }

        private LocalDateTime toEnd(LocalDate to) {
                return to != null ? to.atTime(LocalTime.MAX) : LocalDateTime.of(2100, 12, 31, 23, 59, 59);
        }
}
