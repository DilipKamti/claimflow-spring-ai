package com.claimflow.ai.tools;

import com.claimflow.ai.model.Employee;
import com.claimflow.ai.model.ExpenseClaim;
import com.claimflow.ai.repository.EmployeeRepository;
import com.claimflow.ai.repository.ExpenseClaimRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ExpenseTools {

    public static final double AUTO_APPROVAL_CAP_INR = 5000.0;
    private static final List<String> DISALLOWED_KEYWORDS = List.of(
            "alcohol", "beer", "wine", "whiskey", "liquor", "pub", "bar tab", "nightclub",
            "spa", "casino", "traffic fine", "netflix", "hotstar", "gym membership"
    );

    private static final Logger log = LoggerFactory.getLogger(ExpenseTools.class);

    private final EmployeeRepository employeeRepository;
    private final ExpenseClaimRepository claimRepository;

    public ExpenseTools(EmployeeRepository employeeRepository, ExpenseClaimRepository claimRepository) {
        this.employeeRepository = employeeRepository;
        this.claimRepository = claimRepository;
    }

    @Tool(description = "Get an employee's profile, reporting manager ID, monthly budget, amount spent this month, and remaining budget in INR.")
    public String getEmployeeBudget(
            @ToolParam(description = "Employee ID such as EMP-101") String employeeId) {
        log.info("[TOOL] getEmployeeBudget({})", employeeId);
        return employeeRepository.findById(employeeId.trim().toUpperCase(Locale.ROOT))
                .map(e -> String.format(
                        "Employee %s (%s, %s - %s, Manager: %s) | Monthly Budget: ₹%.0f | Spent: ₹%.0f | Remaining Budget: ₹%.0f",
                        e.getEmployeeId(), e.getFullName(), e.getRoleTitle(), e.getDepartment(),
                        e.getManagerId(), e.getMonthlyBudgetInr(), e.getSpentThisMonthInr(), e.getRemainingBudgetInr()))
                .orElse("ERROR: Employee not found with ID: " + employeeId);
    }

    @Tool(description = "List all previously submitted expense claims for a given employee ID.")
    public String getEmployeeClaims(
            @ToolParam(description = "Employee ID such as EMP-101") String employeeId) {
        log.info("[TOOL] getEmployeeClaims({})", employeeId);
        List<ExpenseClaim> claims = claimRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId.trim().toUpperCase(Locale.ROOT));
        if (claims.isEmpty()) {
            return "No expense claims found for employee " + employeeId;
        }
        StringBuilder sb = new StringBuilder();
        for (ExpenseClaim c : claims) {
            sb.append(String.format("- %s | %s | ₹%.0f | Status: %s | Policy: %s | Reason: %s%n",
                    c.getClaimId(), c.getCategory(), c.getAmountInr(), c.getStatus(), c.getPolicyReference(), c.getDecisionReason()));
        }
        return sb.toString();
    }

    @Tool(description = "Submit and evaluate an expense claim in the database. Applies company policy rules: blocks disallowed items, enforces ₹5,000 auto-approval cap, and checks remaining monthly budget.")
    @Transactional
    public String submitExpenseClaim(
            @ToolParam(description = "Employee ID, e.g., EMP-101") String employeeId,
            @ToolParam(description = "Category: MEALS, TRAVEL, HOTEL, WIFI, WFH, LEARNING, COMMUTE, or WELLNESS") String category,
            @ToolParam(description = "Expense amount in INR (positive number)") double amountInr,
            @ToolParam(description = "Short description of the expense") String description,
            @ToolParam(description = "Policy code cited, e.g., POL-001 through POL-006") String policyReference,
            @ToolParam(description = "True if the expense violates a company policy rule, false otherwise") boolean policyViolationDetected,
            @ToolParam(description = "Short explanation of why it complies or violates policy") String explanation) {

        log.info("[TOOL] submitExpenseClaim(emp={}, cat={}, amount={}, violation={})",
                employeeId, category, amountInr, policyViolationDetected);

        if (amountInr <= 0) {
            return "ERROR: Expense amount must be greater than ₹0.";
        }

        Employee employee = employeeRepository.findById(employeeId.trim().toUpperCase(Locale.ROOT)).orElse(null);
        if (employee == null) {
            return "ERROR: Employee not found: " + employeeId;
        }

        String claimId = "CLM-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        String lowerDesc = (description == null ? "" : description).toLowerCase(Locale.ROOT);
        boolean disallowedKeywordHit = DISALLOWED_KEYWORDS.stream().anyMatch(lowerDesc::contains);

        String finalStatus;
        String finalReason;

        if (policyViolationDetected || disallowedKeywordHit) {
            finalStatus = "REJECTED";
            finalReason = disallowedKeywordHit
                    ? "Rejected automatically: Non-reimbursable expense category detected per corporate policy."
                    : "Rejected per policy: " + explanation;
        } else if (amountInr > AUTO_APPROVAL_CAP_INR) {
            finalStatus = "PENDING_MANAGER";
            finalReason = String.format(
                    "Escalated to Manager (%s): Amount ₹%.0f exceeds ₹%.0f auto-approval limit (POL-001).",
                    employee.getManagerId(), amountInr, AUTO_APPROVAL_CAP_INR);
        } else if (amountInr > employee.getRemainingBudgetInr()) {
            finalStatus = "PENDING_MANAGER";
            finalReason = String.format(
                    "Escalated to Manager (%s): Claim ₹%.0f exceeds remaining monthly budget (₹%.0f).",
                    employee.getManagerId(), amountInr, employee.getRemainingBudgetInr());
        } else {
            finalStatus = "APPROVED";
            finalReason = "Auto-approved: Complies with " + policyReference + " and within remaining monthly budget.";
            employee.setSpentThisMonthInr(employee.getSpentThisMonthInr() + amountInr);
            employeeRepository.save(employee);
        }

        ExpenseClaim saved = claimRepository.save(new ExpenseClaim(
                claimId,
                employee.getEmployeeId(),
                employee.getFullName(),
                employee.getManagerId(),
                category.toUpperCase(Locale.ROOT),
                amountInr,
                finalStatus,
                description,
                finalReason,
                policyReference != null && !policyReference.isBlank() ? policyReference : "POL-001"
        ));

        return String.format(
                "Claim %s recorded | Status: %s | Amount: ₹%.0f | Assigned Manager: %s | Reason: %s | Remaining Budget: ₹%.0f",
                saved.getClaimId(), saved.getStatus(), saved.getAmountInr(), saved.getManagerId(),
                saved.getDecisionReason(), employee.getRemainingBudgetInr());
    }

    @Tool(description = "Withdraw an employee's own expense claim. Only claims currently in PENDING_MANAGER status can be withdrawn.")
    @Transactional
    public String withdrawExpenseClaim(
            @ToolParam(description = "Logged-in Employee ID, e.g., EMP-101") String employeeId,
            @ToolParam(description = "Claim ID to withdraw, e.g., CLM-INIT01") String claimId,
            @ToolParam(description = "Optional reason for withdrawing the claim") String reason) {

        String empId = employeeId.trim().toUpperCase(Locale.ROOT);
        String cId = claimId.trim().toUpperCase(Locale.ROOT);
        log.info("[TOOL] withdrawExpenseClaim(emp={}, claim={})", empId, cId);

        ExpenseClaim claim = claimRepository.findById(cId).orElse(null);
        if (claim == null) {
            return "ERROR: Claim not found with ID: " + cId;
        }
        // Guardrail 1: Ownership check
        if (!claim.getEmployeeId().equalsIgnoreCase(empId)) {
            return "ERROR: You can only withdraw your own expense claims.";
        }
        // Guardrail 2: Status check (only pending claims can be withdrawn)
        if (!"PENDING_MANAGER".equalsIgnoreCase(claim.getStatus())) {
            return String.format(
                    "ERROR: Claim %s cannot be withdrawn because its status is %s. Only PENDING_MANAGER claims can be withdrawn.",
                    claim.getClaimId(), claim.getStatus());
        }

        String note = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Withdrawn by employee before manager review.";

        claim.setStatus("WITHDRAWN");
        claim.setReviewedAt(java.time.LocalDateTime.now());
        claim.setReviewedBy("Withdrawn by Employee");
        claim.setDecisionReason(note);
        claimRepository.save(claim);

        return String.format("Claim %s (₹%.0f, %s) has been WITHDRAWN. Reason: %s",
                claim.getClaimId(), claim.getAmountInr(), claim.getCategory(), note);
    }
}
