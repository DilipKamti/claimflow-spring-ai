package com.claimflow.ai.repository;

import com.claimflow.ai.model.Employee;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, String> {
    Optional<Employee> findByEmailIgnoreCase(String email);
    List<Employee> findByRoleOrderByEmployeeIdAsc(String role);
    List<Employee> findByManagerIdOrderByEmployeeIdAsc(String managerId);
}
