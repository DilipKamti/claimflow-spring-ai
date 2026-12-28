package com.claimflow.ai.config;

import com.claimflow.ai.model.Employee;
import com.claimflow.ai.model.ExpenseClaim;
import com.claimflow.ai.rag.PolicyIngestionService;
import com.claimflow.ai.repository.EmployeeRepository;
import com.claimflow.ai.repository.ExpenseClaimRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final EmployeeRepository employeeRepository;
    private final ExpenseClaimRepository claimRepository;
    private final PolicyIngestionService policyIngestionService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    public DataSeeder(EmployeeRepository employeeRepository,
                      ExpenseClaimRepository claimRepository,
                      PolicyIngestionService policyIngestionService,
                      BCryptPasswordEncoder passwordEncoder,
                      JdbcTemplate jdbcTemplate) {
        this.employeeRepository = employeeRepository;
        this.claimRepository = claimRepository;
        this.policyIngestionService = policyIngestionService;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        seedAccountsIfNeeded();
        seedPoliciesIfEmpty();
    }

    public void resetDemoData() {
        claimRepository.deleteAll();
        seedAccounts();
        seedSamplePendingClaims();
        log.info("Demo accounts (10 employees + 5 managers) and sample claims reset.");
    }

    private void seedAccountsIfNeeded() {
        if (employeeRepository.count() < 15) {
            seedAccounts();
            if (claimRepository.count() == 0) {
                seedSamplePendingClaims();
            }
        }
    }

    private void seedAccounts() {
        String empPass = passwordEncoder.encode("emp123");
        String mgrPass = passwordEncoder.encode("manager123");

        employeeRepository.saveAll(List.of(
                // 5 Managers (Approvers)
                new Employee("MGR-001", "Vikram Rao", "vikram.rao@claimflow.com", mgrPass,
                        "APPROVER", null, "Engineering", "Engineering Manager", 50000, 0),
                new Employee("MGR-002", "Ananya Iyer", "ananya.iyer@claimflow.com", mgrPass,
                        "APPROVER", null, "Sales", "Regional Sales Director", 60000, 0),
                new Employee("MGR-003", "Rajesh Kulkarni", "rajesh.kulkarni@claimflow.com", mgrPass,
                        "APPROVER", null, "Product", "Head of Product", 50000, 0),
                new Employee("MGR-004", "Meera Nair", "meera.nair@claimflow.com", mgrPass,
                        "APPROVER", null, "Marketing", "Marketing Lead", 45000, 0),
                new Employee("MGR-005", "Siddharth Bose", "siddharth.bose@claimflow.com", mgrPass,
                        "APPROVER", null, "Operations", "Operations Manager", 45000, 0),

                // 10 Employees (2 reporting to each Manager)
                new Employee("EMP-101", "Priya Sharma", "priya.sharma@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-001", "Engineering", "Senior Software Engineer", 15000, 3200),
                new Employee("EMP-102", "Rohan Das", "rohan.das@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-001", "Engineering", "Backend Engineer", 15000, 4500),
                new Employee("EMP-103", "Arjun Mehta", "arjun.mehta@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-002", "Sales", "Account Executive", 25000, 8500),
                new Employee("EMP-104", "Kavya Reddy", "kavya.reddy@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-002", "Sales", "Enterprise Sales Specialist", 25000, 6200),
                new Employee("EMP-105", "Neha Verma", "neha.verma@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-003", "Product", "Product Manager", 12000, 10000),
                new Employee("EMP-106", "Aditya Joshi", "aditya.joshi@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-003", "Product", "UX Designer", 12000, 2800),
                new Employee("EMP-107", "Sneha Kapoor", "sneha.kapoor@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-004", "Marketing", "Growth Marketer", 18000, 4000),
                new Employee("EMP-108", "Karthik Menon", "karthik.menon@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-004", "Marketing", "Content Strategist", 16000, 3100),
                new Employee("EMP-109", "Divya Malhotra", "divya.malhotra@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-005", "Operations", "Operations Analyst", 14000, 2500),
                new Employee("EMP-110", "Amit Chatterjee", "amit.chatterjee@claimflow.com", empPass,
                        "EMPLOYEE", "MGR-005", "Operations", "Vendor Coordinator", 14000, 5100)
        ));
        log.info("Seeded 10 Employees and 5 Managers into PostgreSQL with BCrypt credentials.");
    }

    private void seedSamplePendingClaims() {
        claimRepository.saveAll(List.of(
                new ExpenseClaim("CLM-INIT01", "EMP-101", "Priya Sharma", "MGR-001", "LEARNING", 8500,
                        "PENDING_MANAGER",
                        "AWS Solutions Architect certification exam fee",
                        "Escalated to Manager (MGR-001): Amount ₹8500 exceeds ₹5000 auto-approval limit (POL-005).",
                        "POL-005"),
                new ExpenseClaim("CLM-INIT02", "EMP-103", "Arjun Mehta", "MGR-002", "HOTEL", 11200,
                        "PENDING_MANAGER",
                        "2-night hotel stay in Mumbai for Q4 client summit (₹5,600/night)",
                        "Escalated to Manager (MGR-002): Amount ₹11200 exceeds ₹5000 auto-approval limit (POL-001).",
                        "POL-001")
        ));
    }

    private void seedPoliciesIfEmpty() {
        try {
            Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM vector_store", Integer.class);
            if (count != null && count > 0) {
                log.info("Vector store already contains {} policy chunks. Skipping re-ingestion.", count);
                return;
            }
            int total = 0;
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/travel-and-lodging-policy.md"), "POL-001", "travel");
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/meals-and-entertainment-policy.md"), "POL-002", "meals");
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/wifi-and-telecom-policy.md"), "POL-003", "wifi");
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/wfh-equipment-policy.md"), "POL-004", "wfh");
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/learning-and-certifications-policy.md"), "POL-005", "learning");
            total += policyIngestionService.ingestPolicy(new ClassPathResource("policies/commute-and-wellness-policy.md"), "POL-006", "commute");
            log.info("Ingested 6 corporate policies ({} chunks) into vector store.", total);
        } catch (Exception ex) {
            log.error("Policy ingestion failed: {}", ex.getMessage());
        }
    }
}
