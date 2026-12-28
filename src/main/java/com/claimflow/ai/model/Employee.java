package com.claimflow.ai.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "employees")
public class Employee {

    @Id
    private String employeeId;
    private String fullName;
    @Column(unique = true, nullable = false)
    private String email;
    @JsonIgnore
    @Column(nullable = false)
    private String passwordHash;
    @Column(nullable = false)
    private String role; // EMPLOYEE or APPROVER
    private String managerId; // Reporting manager's employeeId (null for managers)
    private String department;
    private String roleTitle;
    private double monthlyBudgetInr;
    private double spentThisMonthInr;

    public Employee() {}

    public Employee(String employeeId, String fullName, String email, String passwordHash,
                    String role, String managerId, String department, String roleTitle,
                    double monthlyBudgetInr, double spentThisMonthInr) {
        this.employeeId = employeeId;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.managerId = managerId;
        this.department = department;
        this.roleTitle = roleTitle;
        this.monthlyBudgetInr = monthlyBudgetInr;
        this.spentThisMonthInr = spentThisMonthInr;
    }

    public double getRemainingBudgetInr() {
        return Math.max(0.0, monthlyBudgetInr - spentThisMonthInr);
    }

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getRoleTitle() { return roleTitle; }
    public void setRoleTitle(String roleTitle) { this.roleTitle = roleTitle; }
    public double getMonthlyBudgetInr() { return monthlyBudgetInr; }
    public void setMonthlyBudgetInr(double monthlyBudgetInr) { this.monthlyBudgetInr = monthlyBudgetInr; }
    public double getSpentThisMonthInr() { return spentThisMonthInr; }
    public void setSpentThisMonthInr(double spentThisMonthInr) { this.spentThisMonthInr = spentThisMonthInr; }
}
