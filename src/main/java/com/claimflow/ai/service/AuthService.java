package com.claimflow.ai.service;

import com.claimflow.ai.dto.AuthUserResponse;
import com.claimflow.ai.dto.DirectoryEntry;
import com.claimflow.ai.model.Employee;
import com.claimflow.ai.model.UserSession;
import com.claimflow.ai.repository.EmployeeRepository;
import com.claimflow.ai.repository.UserSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final EmployeeRepository employeeRepository;
    private final UserSessionRepository sessionRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    public AuthService(
            EmployeeRepository employeeRepository,
            UserSessionRepository sessionRepository,
            BCryptPasswordEncoder passwordEncoder) {
        this.employeeRepository = employeeRepository;
        this.sessionRepository = sessionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public AuthUserResponse login(String email, String rawPassword) {
        Employee user = employeeRepository.findByEmailIgnoreCase(email.trim())
                .filter(e -> passwordEncoder.matches(rawPassword, e.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        String token = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        sessionRepository.save(new UserSession(token, user.getEmployeeId(), now, now.plusHours(12)));
        return toResponse(token, user);
    }

    @Transactional
    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            sessionRepository.deleteById(token);
        }
    }

    public Employee requireUser(String token) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        UserSession session = sessionRepository.findById(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired session"));

        if (session.isExpired()) {
            sessionRepository.deleteById(token);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expired. Please sign in again.");
        }

        return employeeRepository.findById(session.getEmployeeId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found"));
    }

    public Employee requireApprover(String token) {
        Employee user = requireUser(token);
        if (!"APPROVER".equalsIgnoreCase(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Manager approval access required");
        }
        return user;
    }

    public List<DirectoryEntry> listDirectory() {
        return employeeRepository.findAll().stream()
                .map(e -> new DirectoryEntry(
                        e.getEmployeeId(), e.getFullName(), e.getEmail(),
                        e.getRole(), e.getDepartment(), e.getManagerId()))
                .toList();
    }

    public AuthUserResponse toResponse(String token, Employee e) {
        return new AuthUserResponse(
                token, e.getEmployeeId(), e.getFullName(), e.getEmail(),
                e.getRole(), e.getManagerId(), e.getDepartment(), e.getRoleTitle());
    }
}