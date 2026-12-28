package com.claimflow.ai.repository;

import com.claimflow.ai.model.ExpenseClaim;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseClaimRepository extends JpaRepository<ExpenseClaim, String> {
    List<ExpenseClaim> findByEmployeeIdOrderByCreatedAtDesc(String employeeId);

    List<ExpenseClaim> findByManagerIdAndStatusOrderByCreatedAtDesc(String managerId, String status);

    List<ExpenseClaim> findByManagerIdOrderByCreatedAtDesc(String managerId);

    List<ExpenseClaim> findAllByOrderByCreatedAtDesc();

    List<ExpenseClaim> findByEmployeeIdAndCreatedAtBetweenOrderByCreatedAtDesc(
            String employeeId, LocalDateTime start, LocalDateTime end);

    List<ExpenseClaim> findByManagerIdAndCreatedAtBetweenOrderByCreatedAtDesc(
            String managerId, LocalDateTime start, LocalDateTime end);

    List<ExpenseClaim> findByManagerIdAndStatusAndCreatedAtBetweenOrderByCreatedAtDesc(
            String managerId, String status, LocalDateTime start, LocalDateTime end);
}
