# ClaimFlow

**AI-Powered Corporate Expense Approval & Policy Compliance Portal**

ClaimFlow automates employee expense submission, receipt parsing, policy validation, and manager approvals using a local, privacy-first **two-model LLM pipeline** powered by **Spring AI**, **Ollama**, and **PostgreSQL + PGVector**.

> Runs 100% locally—no external LLM API keys or cloud data sharing required.

---

## Table of Contents

- [Overview](#overview)
- [Key Features](#key-features)
- [System Architecture](#system-architecture)
- [Tech Stack](#tech-stack)
- [Why a Two-Model AI Pipeline?](#why-a-two-model-ai-pipeline)
- [Policy Knowledge Base (RAG)](#policy-knowledge-base-rag)
- [Authentication & Security Design](#authentication--security-design)
- [Prerequisites](#prerequisites)
- [Local Setup & Installation](#local-setup--installation)
- [Configuration](#configuration)
- [API Overview](#api-overview)
- [End-to-End Workflows](#end-to-end-workflows)
- [Roadmap](#roadmap)

---

## Overview

Manual expense approvals are slow, error-prone, and force managers to repeatedly cross-check receipts against internal policy PDFs. ClaimFlow solves this by combining:

- **Multimodal Vision Extraction** to read uploaded receipt images automatically.
- **Retrieval-Augmented Generation (RAG)** over corporate expense policies stored in **PGVector**.
- **Tool Calling (`@Tool`)** so the assistant can execute real database actions (submit, query, withdraw) deterministically.
- **Human-in-the-Loop Governance** with manager approval queues, escalation emails, date-range filtering, and CSV audit exports.

---

## Key Features

### Employee Workspace
- **Conversational Expense Assistant**: Submit claims and ask policy questions in natural language.
- **Receipt Upload & Auto-Extraction**: Upload receipt images (up to 5 MB) via `POST /api/agent/receipt`. Vision extraction parses merchant, amount, category, and date, then immediately evaluates the claim against company policies.
- **Expense Withdraw**: Withdraw pending claims directly from the UI confirmation modal, REST API, or assistant tool call.
- **8-Column Claims Table**: Clear tabular tracking of claims including review timestamps (`reviewedAt`), approval state, and category details.
- **Date-Range Filtering**: Filter historical claims by date range with loading state indicators and request cancellation support.

### Manager & Approver Portal
- **Approval Queue**: Review pending employee claims mapped specifically to your direct reports.
- **Manager Escalation Email**: Trigger SMTP email escalations when claims require additional review or attention.
- **Audit Export (CSV)**: Export filtered expense records as CSV files for finance and compliance auditing.
- **Review Tracking**: Automatically records `reviewedAt` timestamps for every approval or rejection decision.

---

## System Architecture

```mermaid
flowchart TB
    User["Employee / Manager UI"] --> Auth["AuthService\n(BCrypt + user_sessions)"]
    Auth --> API["Spring Boot 4.2 REST API"]

    API -->|"POST /api/agent/receipt\n(Multipart <= 5MB)"| Vision["ReceiptExtractionService"]
    Vision -->|"Per-request ChatOptions"| Gemma["Ollama: gemma3:4b\n(Vision Extraction)"]

    API -->|"Chat / Policy / Tool Requests"| Agent["Spring AI Agent"]
    Agent -->|"Per-request ChatOptions"| Qwen["Ollama: qwen2.5:7b\n(RAG, Routing & @Tool Calling)"]
    Agent -->|"Similarity Search"| PGV[("PostgreSQL 16 + PGVector\nPolicies POL-001 to POL-006")]
    Embed["Ollama: nomic-embed-text"] --> PGV

    Agent -->|"@Tool Actions"| DB[("PostgreSQL 16\nClaims, Users, Sessions")]
    API --> DB
    API --> Mail["SMTP Mail Service\n(Manager Escalations)"]
    API --> CSV["CSV Audit Exporter"]
```

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Java 25 |
| **Framework** | Spring Boot 4.2.0 |
| **AI Orchestration** | Spring AI 2.0.2 |
| **Database & Vector Store** | PostgreSQL 16 + PGVector |
| **LLM Runtime** | Ollama (Local Inference) |
| **Reasoning & Tool Model** | `qwen2.5:7b` |
| **Vision Extraction Model** | `gemma3:4b` |
| **Embedding Model** | `nomic-embed-text` |
| **Authentication** | BCrypt Password Hashing + DB-backed `user_sessions` |
| **Build Tool** | Maven |

---

## Why a Two-Model AI Pipeline?

ClaimFlow intentionally separates multimodal extraction and agentic reasoning into two Ollama models configured via **per-request `ChatOptions`**:

1. **`gemma3:4b` (Vision Only)** — Lightweight and accurate for reading receipt images into structured `ReceiptExtraction` records. Because `gemma3:4b` does **not** support native tool calling in Ollama, it is never used for `@Tool` execution or policy routing.
2. **`qwen2.5:7b` (Agent & Tool Calling)** — Handles RAG lookups against PGVector, policy compliance reasoning, and native Spring AI `@Tool` execution (submit, inspect, withdraw).
3. **`nomic-embed-text` (Embeddings)** — Converts corporate policy documents into vector embeddings for semantic retrieval in PGVector.

This separation keeps hardware requirements modest for local development while ensuring reliable tool execution.

---

## Policy Knowledge Base (RAG)

Six corporate expense policies (**`POL-001` through `POL-006`**) are chunked, embedded with `nomic-embed-text`, and indexed inside PostgreSQL + PGVector.

During claim submission or receipt auto-extraction, the assistant retrieves the relevant policy rules before deciding whether to auto-approve, flag, or route the claim for manager review (for example, validating Wi-Fi reimbursements against `POL-003`).

---

## Authentication & Security Design

ClaimFlow uses a clean, database-backed authentication layer designed for easy extension:

- **Password Security**: Passwords are hashed using **BCrypt**.
- **Session Management**: Active logins are tracked in the `user_sessions` table.
- **Seeded Org Hierarchy**: Pre-seeded with **10 employees mapped to 5 managers** for realistic approval queue testing.
- **Swappable Auth Boundary**: All authorization checks are isolated behind:
  - `AuthService.requireUser()`
  - `AuthService.requireApprover()`

  This boundary lets the project swap in **stateless signed JWTs** or trusted API gateway headers later without modifying any RAG or `@Tool` business logic.

---

## Prerequisites

Before running ClaimFlow locally, make sure you have:

- **Java 25** JDK installed
- **Maven** 3.9+ (or the included `./mvnw` wrapper)
- **PostgreSQL 16** with the **PGVector** extension enabled
- **Ollama** installed and running locally (`http://localhost:11434`)

---

## Local Setup & Installation

### 1. Pull Required Ollama Models

```bash
ollama pull qwen2.5:7b
ollama pull gemma3:4b
ollama pull nomic-embed-text
```

### 2. Start PostgreSQL with PGVector

Ensure your database is running and the `vector` extension is enabled:

```sql
CREATE DATABASE claimflow;
\c claimflow
CREATE EXTENSION IF NOT EXISTS vector;
```

### 3. Configure Environment Variables

Never commit secrets to version control. Set database and SMTP credentials in your shell or IDE run configuration:

```bash
# Database
export DB_URL="jdbc:postgresql://localhost:5432/claimflow"
export DB_USERNAME="postgres"
export DB_PASSWORD="your-db-password"

# SMTP (required for Manager Escalation Emails)
export MAIL_HOST="smtp.gmail.com"
export MAIL_PORT="587"
export MAIL_USERNAME="your-email@gmail.com"
export MAIL_PASSWORD="your-app-password"
```

*(Keep these mapped in `src/main/resources/application.yml` using `${VAR_NAME:}` placeholders.)*

### 4. Build and Run

```bash
# Clone the repository
git clone [https://github.com/](https://github.com/)<your-username>/<your-repo-name>.git
cd <your-repo-name>

# Build the project
./mvnw clean package -DskipTests

# Run the application
./mvnw spring-boot:run
```

---

## Configuration

Key settings in `src/main/resources/application.yml`:

- **Multipart File Upload**: Configured to accept receipt images up to **5 MB**.
- **Ollama Per-Request Routing**: Base URL pointing to local Ollama instance with `qwen2.5:7b` and `gemma3:4b` selectable per request.
- **PGVector Store**: Configured for `nomic-embed-text` embeddings and automatic policy indexing (`POL-001` – `POL-006`).
- **Mail (SMTP)**: Externalized via environment variables for manager escalation alerts.

---

## API Overview

| Endpoint / Component | Purpose |
| :--- | :--- |
| `POST /api/agent/receipt` | Upload a receipt image (`multipart/form-data`, max 5 MB), extract structured data via `ReceiptExtractionService`, and evaluate against policies. |
| `AuthService.requireUser()` | Guards employee-scoped endpoints and tool executions. |
| `AuthService.requireApprover()` | Guards manager approval queues, escalations, and audit exports. |
| **Withdraw API & `@Tool`** | Cancels eligible pending claims from either the UI modal or conversational agent. |
| **CSV Audit Export** | Downloads filtered expense records with review timestamps for compliance auditing. |

*(Update this table with your exact controller paths if you want full OpenAPI/Swagger documentation links here.)*

---

## End-to-End Workflows

1. **Receipt Auto-Approval Flow**
   - Employee logs in using a seeded account.
   - Uploads a receipt image (e.g., home internet / Wi-Fi bill) via the assistant.
   - `gemma3:4b` extracts merchant, date, category, and total into a `ReceiptExtraction` record.
   - `qwen2.5:7b` checks `POL-003` via PGVector and executes the appropriate submission/approval tool.
2. **Claim Withdrawal Flow**
   - Employee selects a pending claim (via the UI Withdraw modal or chat).
   - Claim status updates to withdrawn and reflects immediately in the 8-column table.
3. **Manager Review & Audit Flow**
   - Manager logs in to inspect pending claims from their mapped direct reports.
   - Approves, rejects, or triggers an **escalation email**.
   - Filters completed decisions by date range (`reviewedAt`) and exports the result as a **CSV audit report**.

---

## Roadmap

- [ ] **JWT Authentication & Refresh Tokens** — Replace DB `user_sessions` lookups behind `AuthService` with stateless signed JWT access/refresh tokens.
- [ ] **Manual New Claim Form & Self-Service Signup** — Add a structured form beside the chat assistant plus user registration beyond the 10 seeded accounts.
- [ ] **Manager Receipt Preview** — Persist uploaded receipt images so approvers can view the original receipt inside each Approval Queue card.
- [ ] **Duplicate Claim Detection** — Deterministically block accidental double-submissions (matching employee, category, amount, and date).
- [ ] **Status Filter Dropdown** — Pair an `All / Pending / Approved / Rejected / Withdrawn` filter with the existing date-range filter and CSV export.

---

## License

This project is built for portfolio, learning, and demonstration purposes. Add a `LICENSE` file (e.g., MIT) if you plan to open-source it.