package com.claimflow.ai.service;

import com.claimflow.ai.dto.ChatRequest;
import com.claimflow.ai.dto.ChatResponse;
import com.claimflow.ai.dto.RouteDecision;
import com.claimflow.ai.model.Employee;
import com.claimflow.ai.tools.ExpenseTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class ExpenseAgentService {

    private static final Logger log = LoggerFactory.getLogger(ExpenseAgentService.class);

    private final ChatClient chatClient;
    private final MessageChatMemoryAdvisor memoryAdvisor;
    private final RetrievalAugmentationAdvisor strictPolicyRagAdvisor;
    private final RetrievalAugmentationAdvisor agentRagAdvisor;
    private final ExpenseTools expenseTools;

    public ExpenseAgentService(
            ChatClient chatClient,
            MessageChatMemoryAdvisor memoryAdvisor,
            @Qualifier("strictPolicyRagAdvisor") RetrievalAugmentationAdvisor strictPolicyRagAdvisor,
            @Qualifier("agentRagAdvisor") RetrievalAugmentationAdvisor agentRagAdvisor,
            ExpenseTools expenseTools) {
        this.chatClient = chatClient;
        this.memoryAdvisor = memoryAdvisor;
        this.strictPolicyRagAdvisor = strictPolicyRagAdvisor;
        this.agentRagAdvisor = agentRagAdvisor;
        this.expenseTools = expenseTools;
    }

    public ChatResponse handleMessage(Employee currentUser, ChatRequest request) {
        long start = System.currentTimeMillis();
        RouteDecision route = classifyIntent(request.message());
        String mode = "POLICY_QA".equalsIgnoreCase(route.routeMode()) ? "POLICY_QA" : "CLAIM_ACTION";

        if ("APPROVER".equalsIgnoreCase(currentUser.getRole()) && "CLAIM_ACTION".equals(mode)) {
            mode = "POLICY_QA";
        }

        String reply;
        if ("POLICY_QA".equals(mode)) {
            reply = chatClient.prompt()
                    .system("""
                            You are ClaimFlow Assistant, a corporate expense policy specialist.
                            Answer the user's question strictly using the retrieved policy documents (POL-001 through POL-006).
                            Always cite the policy code and exact INR limits clearly and concisely.
                            """)
                    .user(request.message())
                    .advisors(memoryAdvisor, strictPolicyRagAdvisor)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, request.sessionId()))
                    .call()
                    .content();
        } else {
            String userContext = String.format(
                    "Logged-in Employee: %s (%s, %s, Manager: %s). Always use employeeId=%s for tool calls.%nUser message: %s",
                    currentUser.getEmployeeId(), currentUser.getFullName(), currentUser.getDepartment(),
                    currentUser.getManagerId(), currentUser.getEmployeeId(), request.message());

            reply = chatClient.prompt()
                    .system("""
                            You are ClaimFlow Assistant, an automated corporate expense reimbursement specialist.
                            Follow these steps strictly:
                            1. Read the retrieved company policy documents carefully (POL-001 through POL-006).
                            2. When submitting an expense, call getEmployeeBudget first for the logged-in employee ID to check their remaining monthly budget.
                            3. When submitting an expense, call submitExpenseClaim with the logged-in employeeId, exact INR amount, category (MEALS, TRAVEL, HOTEL, WIFI, WFH, LEARNING, COMMUTE, or WELLNESS), policy code, and set policyViolationDetected=true if the item violates policy (e.g., alcohol, Netflix/OTT bundles, gym membership, exceeding monthly Wi-Fi ₹1,500 cap, or exceeding meal/hotel caps).
                            4. Never override the status returned by the tool. Clearly report the Claim ID, final status (APPROVED, PENDING_MANAGER, REJECTED, or WITHDRAWN), policy code, and remaining budget if applicable.
                            5. When the user asks to withdraw or cancel a pending claim, call withdrawExpenseClaim directly with the logged-in employeeId, the claimId, and their reason.
                            """)
                    .user(userContext)
                    .tools(expenseTools)
                    .advisors(memoryAdvisor, agentRagAdvisor)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, request.sessionId()))
                    .call()
                    .content();
        }

        long latency = System.currentTimeMillis() - start;
        return new ChatResponse(request.sessionId(), mode, route.reasoning(), reply, latency);
    }

    private RouteDecision classifyIntent(String message) {
        try {
            RouteDecision decision = chatClient.prompt()
                    .system("""
                            Classify the user message into exactly one routeMode:
                            - POLICY_QA: General questions asking about expense rules, Wi-Fi limits, caps, or policies without submitting, withdrawing, or checking a claim/budget.
                            - CLAIM_ACTION: Submitting an expense claim, withdrawing or canceling a pending claim, checking budget, checking claim status, or requesting reimbursement.
                            Provide a short one-sentence reasoning.
                            """)
                    .user(message)
                    .call()
                    .entity(RouteDecision.class);
            if (decision != null && decision.routeMode() != null) {
                return decision;
            }
        } catch (Exception ex) {
            log.warn("Router fallback triggered: {}", ex.getMessage());
        }
        return new RouteDecision("CLAIM_ACTION", "Defaulted to claim processing.");
    }
}
