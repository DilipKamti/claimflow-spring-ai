let currentUser = null;
let authToken = localStorage.getItem("cf_token");
let chatSessionId = "sess-" + Math.random().toString(36).slice(2, 8);
let directoryList = [];
let pendingWithdrawId = null;
let selectedReceiptFile = null;

const STATUS_LABELS = {
  APPROVED: "Approved",
  PENDING_MANAGER: "Pending",
  REJECTED: "Rejected",
  WITHDRAWN: "Withdrawn",
};

function escapeHtml(val) {
  return String(val ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function showToast(msg) {
  const t = document.getElementById("toast");
  t.textContent = msg;
  t.style.display = "block";
  setTimeout(() => (t.style.display = "none"), 3200);
}

function formatDateTime(iso) {
  if (!iso) return "—";
  const d = new Date(iso);
  return isNaN(d.getTime())
    ? "—"
    : d.toLocaleString("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      });
}

function formatDateParts(iso) {
  if (!iso) return '<span style="color:#94a3b8;">—</span>';
  const d = new Date(iso);
  if (isNaN(d.getTime())) return escapeHtml(iso);
  const dateStr = d.toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
  const timeStr = d.toLocaleTimeString("en-IN", {
    hour: "2-digit",
    minute: "2-digit",
    hour12: true,
  });
  return `${dateStr}<br/><span style="color:#94a3b8;font-size:0.72rem;">${timeStr}</span>`;
}

function buildDateQuery(fromId, toId) {
  const from = document.getElementById(fromId)?.value || "";
  const to = document.getElementById(toId)?.value || "";
  const params = new URLSearchParams();
  if (from) params.set("from", from);
  if (to) params.set("to", to);
  const qs = params.toString();
  return qs ? `?${qs}` : "";
}

function clearEmpDates() {
  const f = document.getElementById("empFromDate");
  const t = document.getElementById("empToDate");
  if (f) f.value = "";
  if (t) t.value = "";
  refreshAll();
}

function clearMgrDates() {
  const f = document.getElementById("mgrFromDate");
  const t = document.getElementById("mgrToDate");
  if (f) f.value = "";
  if (t) t.value = "";
  refreshAll();
}

async function api(url, opts = {}) {
  const headers = {
    "Content-Type": "application/json",
    ...(opts.headers || {}),
  };

  if (authToken) headers["X-Auth-Token"] = authToken;

  const res = await fetch(url, { ...opts, headers });

  if (res.status === 401 && url !== "/api/auth/login") {
    logout(true);
    throw new Error("Session expired");
  }

  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.message || "Request failed (" + res.status + ")");
  }

  return res.json();
}

async function loadDirectory() {
  try {
    directoryList = await api("/api/auth/directory");

    const sel = document.getElementById("quickSelect");
    const managers = directoryList.filter((u) => u.role === "APPROVER");
    const employees = directoryList.filter((u) => u.role === "EMPLOYEE");

    sel.innerHTML =
      `<option value="">Select an employee or manager to auto-fill...</option>` +
      `<optgroup label="Managers (Approvers) — password: manager123">` +
      managers
        .map(
          (m) =>
            `<option value="${m.email}|manager123">${m.fullName} (${m.employeeId} • ${m.department})</option>`,
        )
        .join("") +
      `</optgroup>` +
      `<optgroup label="Employees — password: emp123">` +
      employees
        .map(
          (e) =>
            `<option value="${e.email}|emp123">${e.fullName} (${e.employeeId} • ${e.department} → ${e.managerId})</option>`,
        )
        .join("") +
      `</optgroup>`;
  } catch {}
}

function fillFromDirectory(val) {
  if (!val) return;
  const [email, pass] = val.split("|");
  document.getElementById("emailInput").value = email;
  document.getElementById("passInput").value = pass;
}

document.getElementById("loginForm").addEventListener("submit", (e) => {
  e.preventDefault();
  doLogin(
    document.getElementById("emailInput").value,
    document.getElementById("passInput").value,
  );
});

async function doLogin(email, password) {
  const errBox = document.getElementById("loginError");
  const btn = document.getElementById("loginBtn");

  errBox.style.display = "none";
  btn.disabled = true;
  btn.textContent = "Signing in...";

  try {
    const data = await api("/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password }),
    });

    authToken = data.token;
    localStorage.setItem("cf_token", authToken);
    currentUser = data;
    chatSessionId =
      "sess-" + data.employeeId + "-" + Math.random().toString(36).slice(2, 6);

    enterApp();
  } catch (e) {
    errBox.textContent = e.message || "Invalid email or password";
    errBox.style.display = "block";
  } finally {
    btn.disabled = false;
    btn.textContent = "Sign In";
  }
}

async function logout(silent = false) {
  if (!silent && authToken) {
    await api("/api/auth/logout", { method: "POST" }).catch(() => {});
  }

  authToken = null;
  currentUser = null;
  localStorage.removeItem("cf_token");

  document.getElementById("appShell").style.display = "none";
  document.getElementById("loginScreen").style.display = "grid";

  loadDirectory();
}

function enterApp() {
  document.getElementById("loginScreen").style.display = "none";
  document.getElementById("appShell").style.display = "grid";

  document.getElementById("sideName").textContent = currentUser.fullName;
  document.getElementById("sideTitle").textContent =
    `${currentUser.employeeId} • ${currentUser.department}`;

  const rp = document.getElementById("sideRole");
  rp.textContent = currentUser.role === "APPROVER" ? "MANAGER" : "EMPLOYEE";
  rp.className = "role-pill " + currentUser.role;

  const nav = document.getElementById("navMenu");

  if (currentUser.role === "APPROVER") {
    nav.innerHTML = `
      <button class="active"
        onclick="openTab('mgr-queue', 'Pending Approvals', 'Review escalated expense claims from your direct reports', this)">
        <span>Approval Queue</span>
        <span class="count-pill" id="navPendingBadge">0</span>
      </button>
      <button onclick="openTab('mgr-audit', 'Team Budgets & History', 'Track monthly allowance usage across your team', this)">
        Team Budgets &amp; History
      </button>
      <button onclick="openTab('mgr-ai', 'Policy Assistant', 'Quickly verify reimbursement limits and eligibility', this)">
        Policy Assistant
      </button>
      <button onclick="openTab('policies', 'Corporate Policies', 'Active company reimbursement guidelines', this)">
        Company Policies
      </button>
    `;

    document.getElementById("mgrChatLog").innerHTML =
      `<div class="msg agent">Welcome back, ${escapeHtml(currentUser.fullName)}. Ask any question about our corporate expense policies before signing off on a claim.</div>`;

    openTab(
      "mgr-queue",
      "Pending Approvals",
      "Review escalated expense claims from your direct reports",
      nav.children[0],
    );
  } else {
    nav.innerHTML = `
      <button class="active"
        onclick="openTab('emp-desk', 'My Expense Desk', 'Submit claims and monitor your monthly allowance', this)">
        Expense Desk
      </button>
      <button onclick="openTab('policies', 'Corporate Policies', 'Active company reimbursement guidelines', this)">
        Company Policies
      </button>
    `;

    document.getElementById("empChatLog").innerHTML =
      `<div class="msg agent">Hi ${escapeHtml(currentUser.fullName)}! Describe an expense (travel, home Wi-Fi, meals, WFH gear, or certifications) to file a claim, or ask any policy question.</div>`;

    openTab(
      "emp-desk",
      "My Expense Desk",
      "Submit claims and monitor your monthly allowance",
      nav.children[0],
    );
  }

  loadPolicies();
  refreshAll();
}

function openTab(paneId, title, sub, btn) {
  document
    .querySelectorAll(".tab-pane")
    .forEach((p) => p.classList.remove("active"));
  document.getElementById("pane-" + paneId).classList.add("active");

  document
    .querySelectorAll("#navMenu button")
    .forEach((b) => b.classList.remove("active"));
  if (btn) btn.classList.add("active");

  document.getElementById("topTitle").textContent = title;
  document.getElementById("topSub").textContent = sub;
}

async function refreshAll() {
  if (!currentUser) return;

  if (currentUser.role === "APPROVER") {
    const data = await api(
      "/api/approver/dashboard" + buildDateQuery("mgrFromDate", "mgrToDate"),
    );
    renderApprover(data);
  } else {
    const data = await api(
      "/api/employee/dashboard" + buildDateQuery("empFromDate", "empToDate"),
    );
    renderEmployee(data);
  }
}

function renderEmployee(data) {
  const e = data.employee;
  const claims = data.claims || [];

  const pct = Math.min(
    100,
    Math.round((e.spentThisMonthInr / e.monthlyBudgetInr) * 100),
  );

  document.getElementById("eBudget").textContent =
    "₹" + e.monthlyBudgetInr.toLocaleString("en-IN");
  document.getElementById("eMgrLbl").textContent =
    "Manager: " + (data.managerName || "—");
  document.getElementById("eSpent").textContent =
    "₹" + e.spentThisMonthInr.toLocaleString("en-IN");
  document.getElementById("eRem").textContent =
    "₹" + e.remainingBudgetInr.toLocaleString("en-IN");
  document.getElementById("eCount").textContent = claims.length;

  const bar = document.getElementById("eBar");
  bar.style.width = pct + "%";
  bar.className = "bar-fill " + (pct > 75 ? "warn" : "");

  renderEmployeeClaims(claims);
}

function renderEmployeeClaims(claims) {
  const tbody = document.getElementById("empClaimsBody");
  if (!claims || claims.length === 0) {
    tbody.innerHTML =
      '<tr><td colspan="8" style="text-align:center;color:var(--muted);padding:20px;">No claims found for the selected period.</td></tr>';
    return;
  }

  tbody.innerHTML = claims
    .map((c) => {
      const rawStatus = (c.status || "").toUpperCase();
      const isPending = rawStatus === "PENDING_MANAGER";
      const statusLabel =
        STATUS_LABELS[rawStatus] || rawStatus.replace("_", " ");
      const amount = Number(c.amountInr || 0).toLocaleString("en-IN");

      const commentText =
        rawStatus === "WITHDRAWN"
          ? c.decisionReason || "No reason provided"
          : c.managerComment || c.decisionReason || "";

      const reviewedBy =
        rawStatus === "WITHDRAWN"
          ? "Withdrawn"
          : c.reviewedBy || (isPending ? "Awaiting Manager" : "—");

      const actionHtml = isPending
        ? `<button type="button" class="btn-withdraw" onclick="openWithdrawModal('${escapeHtml(c.claimId)}', '${escapeHtml(amount)}')">Withdraw</button>`
        : '<span style="color:#cbd5e1;font-size:0.8rem;">—</span>';

      return `
      <tr>
        <td style="font-weight:700;white-space:nowrap;">${escapeHtml(c.claimId)}</td>
        <td>
          <div style="font-weight:600;">${escapeHtml(c.category)}</div>
          <div style="color:var(--muted);font-size:0.73rem;">${escapeHtml(c.policyReference || "—")}</div>
        </td>
        <td style="font-weight:700;white-space:nowrap;">₹${amount}</td>
        <td style="font-size:0.78rem;white-space:nowrap;">${formatDateParts(c.createdAt)}</td>
        <td><span class="badge ${escapeHtml(rawStatus)}">${escapeHtml(statusLabel)}</span></td>
        <td style="font-size:0.78rem;white-space:nowrap;">${formatDateParts(c.reviewedAt)}</td>
        <td style="font-size:0.75rem;color:var(--muted);min-width:160px;">
          <div style="font-weight:500;color:#334155;">${escapeHtml(reviewedBy)}</div>
          ${commentText ? `<div style="font-style:italic;margin-top:2px;">“${escapeHtml(commentText)}”</div>` : ""}
        </td>
        <td style="text-align:center;white-space:nowrap;">${actionHtml}</td>
      </tr>`;
    })
    .join("");
}

function renderApprover(data) {
  const pending = data.pendingClaims || [];
  const all = data.teamClaims || [];
  const team = data.teamMembers || [];

  document.getElementById("mPending").textContent = pending.length;
  document.getElementById("mApproved").textContent = all.filter(
    (c) => c.status === "APPROVED",
  ).length;
  document.getElementById("mRejected").textContent = all.filter(
    (c) => c.status === "REJECTED",
  ).length;
  document.getElementById("mTeamCount").textContent = team.length;

  const badge = document.getElementById("navPendingBadge");
  if (badge) badge.textContent = pending.length;

  document.getElementById("queueGrid").innerHTML = pending.length
    ? pending
        .map(
          (c) => `
        <div class="review-card">
          <div class="review-top">
            <div>
              <span class="badge PENDING_MANAGER">
                ${escapeHtml(c.claimId)} • ${escapeHtml(c.category)}
              </span>
              <div style="font-weight:700;margin-top:6px;">
                ${escapeHtml(c.employeeName)}
                <span style="color:var(--muted);font-weight:400;">
                  (${escapeHtml(c.employeeId)})
                </span>
              </div>
              <div style="font-size:0.72rem;color:#64748b;margin-top:2px;">
                Submitted: ${formatDateTime(c.createdAt)}
              </div>
            </div>
            <div class="review-amt">₹${Number(c.amountInr || 0).toLocaleString("en-IN")}</div>
          </div>
          <div style="font-size:0.83rem;color:#334155;">${escapeHtml(c.description)}</div>
          <div class="review-reason">
            <strong>${escapeHtml(c.policyReference)}:</strong> ${escapeHtml(c.decisionReason)}
          </div>
          <input
            id="note-${escapeHtml(c.claimId)}"
            type="text"
            placeholder="Add a review note (optional)..."
          />
          <div class="review-actions">
            <button class="btn-approve" onclick="decide('${escapeHtml(c.claimId)}', 'APPROVE')">
              Approve &amp; Reimburse
            </button>
            <button class="btn-reject" onclick="decide('${escapeHtml(c.claimId)}', 'REJECT')">
              Reject Claim
            </button>
          </div>
        </div>
      `,
        )
        .join("")
    : `<div style="color:var(--muted);font-size:0.88rem;padding:12px 0;">
        All caught up! No pending claims from your direct reports.
      </div>`;

  document.getElementById("mgrEmpBody").innerHTML = team
    .map(
      (e) => `
    <tr>
      <td><strong>${escapeHtml(e.fullName)}</strong> (${escapeHtml(e.employeeId)})</td>
      <td>${escapeHtml(e.roleTitle)}</td>
      <td>₹${Number(e.monthlyBudgetInr || 0).toLocaleString("en-IN")}</td>
      <td>₹${Number(e.spentThisMonthInr || 0).toLocaleString("en-IN")}</td>
      <td><strong>₹${Number(e.remainingBudgetInr || 0).toLocaleString("en-IN")}</strong></td>
    </tr>
  `,
    )
    .join("");

  document.getElementById("mgrLedgerBody").innerHTML = all.length
    ? all
        .map(
          (c) => `<tr>
        <td>
          <strong>${escapeHtml(c.claimId)}</strong>
          <div style="font-size:0.7rem;color:#64748b;margin-top:2px;">
            Submitted: ${formatDateTime(c.createdAt)}
            ${c.reviewedAt ? `<br/>Reviewed: ${formatDateTime(c.reviewedAt)}` : ""}
          </div>
        </td>
        <td>${escapeHtml(c.employeeName)} (${escapeHtml(c.employeeId)})</td>
        <td>${escapeHtml(c.category)}</td>
        <td>₹${Number(c.amountInr || 0).toLocaleString("en-IN")}</td>
        <td>
          <span class="badge ${escapeHtml(c.status)}">
            ${escapeHtml(STATUS_LABELS[c.status] || c.status.replace("_", " "))}
          </span>
        </td>
        <td>${escapeHtml(c.reviewedBy || "Pending")}</td>
        <td style="font-size:0.75rem;color:var(--muted)">
          ${escapeHtml(c.managerComment || c.decisionReason || "")}
        </td>
      </tr>`,
        )
        .join("")
    : `<tr>
        <td colspan="7" style="text-align:center;color:var(--muted);padding:18px;">
          No team claims found for the selected period.
        </td>
      </tr>`;
}

async function decide(claimId, action) {
  const note = document.getElementById("note-" + claimId)?.value || "";
  try {
    await api(`/api/approver/claims/${claimId}/decision`, {
      method: "POST",
      body: JSON.stringify({ action, comment: note }),
    });
    showToast(
      action === "APPROVE"
        ? `Claim ${claimId} approved.`
        : `Claim ${claimId} rejected.`,
    );
    refreshAll();
  } catch (e) {
    showToast("Error: " + e.message);
  }
}

function openWithdrawModal(claimId, formattedAmount) {
  pendingWithdrawId = claimId;
  document.getElementById("wmClaimId").textContent = claimId;
  document.getElementById("wmAmount").textContent = "₹" + formattedAmount;
  document.getElementById("wmReason").value = "";
  document.getElementById("withdrawModal").classList.add("open");
}

function closeWithdrawModal() {
  pendingWithdrawId = null;
  document.getElementById("withdrawModal").classList.remove("open");
}

async function confirmWithdraw() {
  if (!pendingWithdrawId) return;

  const claimId = pendingWithdrawId;
  const reason = document.getElementById("wmReason").value.trim();
  const btn = document.getElementById("wmConfirmBtn");

  btn.disabled = true;
  btn.textContent = "Withdrawing...";

  try {
    await api(`/api/employee/claims/${claimId}/withdraw`, {
      method: "POST",
      body: JSON.stringify({ reason }),
    });
    closeWithdrawModal();
    showToast(`Claim ${claimId} withdrawn.`);
    refreshAll();
  } catch (e) {
    showToast("Error: " + e.message);
  } finally {
    btn.disabled = false;
    btn.textContent = "Confirm Withdraw";
  }
}

function onReceiptPicked(input) {
  if (input.files && input.files[0]) {
    selectedReceiptFile = input.files[0];
    document.getElementById("attachName").textContent =
      "Attached receipt: " + selectedReceiptFile.name;
    document.getElementById("attachBar").classList.add("show");
  }
}

function clearReceipt() {
  selectedReceiptFile = null;
  document.getElementById("receiptFile").value = "";
  document.getElementById("attachBar").classList.remove("show");
}

async function handleChatSubmit(e, prefix) {
  e.preventDefault();
  const inp = document.getElementById(prefix + "ChatInput");
  const msg = inp.value.trim();

  if (prefix === "emp" && selectedReceiptFile) {
    const fileToSend = selectedReceiptFile;
    inp.value = "";
    clearReceipt();
    await sendReceipt(fileToSend, msg);
    return;
  }

  if (!msg) return;
  inp.value = "";
  sendChat(prefix, msg);
}

function appendChat(prefix, role, text, meta = null) {
  const log = document.getElementById(prefix + "ChatLog");
  if (!log) return;

  const d = document.createElement("div");
  d.className = "msg " + role;

  if (meta && meta.routeMode) {
    const label =
      meta.routeMode === "POLICY_QA" ? "Policy Check" : "Claim Processed";
    const m = document.createElement("div");
    m.className = "msg-meta";
    m.innerHTML = `<span class="badge ${escapeHtml(meta.routeMode)}">${label}</span>`;
    d.appendChild(m);
  }

  d.appendChild(document.createTextNode(text ?? "(No response text returned)"));
  log.appendChild(d);
  log.scrollTop = log.scrollHeight;
}

async function sendChat(prefix, message) {
  const btn = document.getElementById(prefix + "SendBtn");
  appendChat(prefix, "user", message);
  btn.disabled = true;
  btn.textContent = "Processing...";

  try {
    const data = await api("/api/agent/chat", {
      method: "POST",
      body: JSON.stringify({
        sessionId: chatSessionId,
        message,
      }),
    });
    appendChat(prefix, "agent", data.reply, data);
    await refreshAll();
  } catch (e) {
    appendChat(prefix, "agent", "Unable to process request: " + e.message);
  } finally {
    btn.disabled = false;
    btn.textContent = prefix === "mgr" ? "Ask" : "Submit";
  }
}

async function sendReceipt(file, note) {
  const btn = document.getElementById("empSendBtn");
  appendChat(
    "emp",
    "user",
    `[Receipt Uploaded: ${file.name}]${note ? " " + note : ""}`,
  );
  btn.disabled = true;
  btn.textContent = "Scanning...";

  try {
    const formData = new FormData();
    formData.append("file", file);
    formData.append("sessionId", chatSessionId);
    if (note) formData.append("note", note);

    const res = await fetch("/api/agent/receipt", {
      method: "POST",
      headers: { "X-Auth-Token": authToken },
      body: formData,
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.message || "Receipt scan failed");

    const replyText = data.reply || data.response || JSON.stringify(data);
    appendChat("emp", "agent", replyText, data);
    await refreshAll();
  } catch (e) {
    appendChat("emp", "agent", "Unable to process receipt: " + e.message);
  } finally {
    btn.disabled = false;
    btn.textContent = "Submit";
  }
}

async function exportAuditCsv() {
  const from = document.getElementById("mgrFromDate")?.value || "";
  const to = document.getElementById("mgrToDate")?.value || "";
  const qs = buildDateQuery("mgrFromDate", "mgrToDate");

  try {
    const res = await fetch("/api/approver/claims/export" + qs, {
      headers: { "X-Auth-Token": authToken },
    });
    if (!res.ok) {
      showToast("Unable to export audit log. Please sign in again.");
      return;
    }

    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    const rangeTag =
      from || to
        ? `${from || "start"}_to_${to || "today"}`
        : new Date().toISOString().slice(0, 10);

    a.href = url;
    a.download = `claimflow-audit-${rangeTag}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
    showToast("Audit CSV downloaded.");
  } catch (err) {
    showToast("Export failed: " + err.message);
  }
}

async function loadPolicies() {
  const policies = await api("/api/policies");
  document.getElementById("policyGrid").innerHTML = policies
    .map(
      (p) => `
    <div class="policy-card">
      <span class="badge POLICY_QA">${escapeHtml(p.code)}</span>
      <h3 style="margin:8px 0 0;font-size:0.95rem;">${escapeHtml(p.title)}</h3>
      <pre>${escapeHtml(p.content)}</pre>
    </div>
  `,
    )
    .join("");
}

async function resetDemo() {
  await api("/api/demo/reset", { method: "POST" });
  showToast("Demo data restored.");
  refreshAll();
}

(async function init() {
  loadDirectory();
  if (authToken) {
    try {
      currentUser = await api("/api/auth/me");
      enterApp();
    } catch {
      logout(true);
    }
  }
})();
