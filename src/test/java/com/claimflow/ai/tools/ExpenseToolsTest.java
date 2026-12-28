package com.claimflow.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.claimflow.ai.model.Employee;
import com.claimflow.ai.model.ExpenseClaim;
import com.claimflow.ai.repository.EmployeeRepository;
import com.claimflow.ai.repository.ExpenseClaimRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExpenseToolsTest {

    private EmployeeRepository employeeRepository;
    private ExpenseClaimRepository claimRepository;
    private ExpenseTools expenseTools;

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        claimRepository = mock(ExpenseClaimRepository.class);
        expenseTools = new ExpenseTools(employeeRepository, claimRepository);
        when(claimRepository.save(any(ExpenseClaim.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void autoApprovesCompliantWifiClaimWithinBudget() {
        Employee emp = new Employee("EMP-101", "Priya Sharma", "priya.sharma@claimflow.com", "hashed",
                "EMPLOYEE", "MGR-001", "Engineering", "Senior SWE", 15000, 3200);
        when(employeeRepository.findById("EMP-101")).thenReturn(Optional.of(emp));

        String result = expenseTools.submitExpenseClaim(
                "EMP-101", "WIFI", 1299, "Monthly Airtel Xstream home fiber bill", "POL-003", false, "Within ₹1,500 Wi-Fi cap");

        assertThat(result).contains("Status: APPROVED");
        assertThat(emp.getSpentThisMonthInr()).isEqualTo(4499.0);
        verify(employeeRepository).save(emp);
    }

    @Test
    void routesClaimAbove5000ToReportingManager() {
        Employee emp = new Employee("EMP-103", "Arjun Mehta", "arjun.mehta@claimflow.com", "hashed",
                "EMPLOYEE", "MGR-002", "Sales", "AE", 25000, 8500);
        when(employeeRepository.findById("EMP-103")).thenReturn(Optional.of(emp));

        String result = expenseTools.submitExpenseClaim(
                "EMP-103", "HOTEL", 11000, "2-night hotel stay in Mumbai", "POL-001", false, "Within nightly cap");

        assertThat(result).contains("Status: PENDING_MANAGER");
        assertThat(result).contains("MGR-002");
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void rejectsDisallowedExpenseDeterministically() {
        Employee emp = new Employee("EMP-101", "Priya Sharma", "priya.sharma@claimflow.com", "hashed",
                "EMPLOYEE", "MGR-001", "Engineering", "Senior SWE", 15000, 3200);
        when(employeeRepository.findById("EMP-101")).thenReturn(Optional.of(emp));

        String result = expenseTools.submitExpenseClaim(
                "EMP-101", "MEALS", 1800, "Team drinks and alcohol at pub", "POL-002", false, "Disallowed");

        assertThat(result).contains("Status: REJECTED");
        verify(employeeRepository, never()).save(any());
    }

    @Test
    void withdrawsOwnPendingClaim() {
            ExpenseClaim pending = new ExpenseClaim("CLM-INIT01", "EMP-101", "Priya Sharma", "MGR-001",
                            "LEARNING", 8500, "PENDING_MANAGER", "AWS Cert", "Over cap", "POL-005");
            when(claimRepository.findById("CLM-INIT01")).thenReturn(Optional.of(pending));

            String result = expenseTools.withdrawExpenseClaim("EMP-101", "CLM-INIT01", "Rescheduling exam");

            assertThat(result).contains("WITHDRAWN");
            assertThat(pending.getStatus()).isEqualTo("WITHDRAWN");
            verify(claimRepository).save(pending);
    }

    @Test
    void blocksWithdrawForAlreadyApprovedClaim() {
            ExpenseClaim approved = new ExpenseClaim("CLM-APP01", "EMP-101", "Priya Sharma", "MGR-001",
                            "WIFI", 1299, "APPROVED", "Wi-Fi bill", "Auto-approved", "POL-003");
            when(claimRepository.findById("CLM-APP01")).thenReturn(Optional.of(approved));

            String result = expenseTools.withdrawExpenseClaim("EMP-101", "CLM-APP01", "Mistake");

            assertThat(result).contains("ERROR").contains("cannot be withdrawn");
            verify(claimRepository, never()).save(any());
    }
}
