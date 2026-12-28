package com.claimflow.ai.repository;

import com.claimflow.ai.model.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, String> {
    void deleteByEmployeeId(String employeeId);
}
