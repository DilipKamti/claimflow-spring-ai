package com.claimflow.ai.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "expense_claims")
public class ExpenseClaim {

    @Id
    private String claimId;
    private String employeeId;
    private String employeeName;
    private String managerId;
    private String category;
    private double amountInr;
    private String status; // APPROVED, PENDING_MANAGER, REJECTED
    @Column(length = 1000)
    private String description;
    @Column(length = 1000)
    private String decisionReason;
    private String policyReference;
    private String reviewedBy;
    @Column(length = 500)
    private String managerComment;
    private LocalDateTime createdAt;
    private LocalDateTime reviewedAt;

    public ExpenseClaim() {}

    public ExpenseClaim(String claimId, String employeeId, String employeeName, String managerId,
                        String category, double amountInr, String status, String description,
                        String decisionReason, String policyReference) {
        this.claimId = claimId;
        this.employeeId = employeeId;
        this.employeeName = employeeName;
        this.managerId = managerId;
        this.category = category;
        this.amountInr = amountInr;
        this.status = status;
        this.description = description;
        this.decisionReason = decisionReason;
        this.policyReference = policyReference;
        this.reviewedBy = "APPROVED".equals(status) || "REJECTED".equals(status) ? "Automated Policy Engine" : null;
        this.createdAt = LocalDateTime.now();
        this.reviewedAt = ("APPROVED".equals(status) || "REJECTED".equals(status)) ? this.createdAt : null;
    }

    public String getClaimId() { return claimId; }
    public void setClaimId(String claimId) { this.claimId = claimId; }
    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getEmployeeName() { return employeeName; }
    public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public double getAmountInr() { return amountInr; }
    public void setAmountInr(double amountInr) { this.amountInr = amountInr; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getDecisionReason() { return decisionReason; }
    public void setDecisionReason(String decisionReason) { this.decisionReason = decisionReason; }
    public String getPolicyReference() { return policyReference; }
    public void setPolicyReference(String policyReference) { this.policyReference = policyReference; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getManagerComment() { return managerComment; }
    public void setManagerComment(String managerComment) { this.managerComment = managerComment; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    
    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }
}
