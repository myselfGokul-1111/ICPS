package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;
import java.util.*;

/**
 * ClaimForm — manages the Claims collection.
 *
 * Constraints enforced:
 *  #13 claim_id unique
 *  #14 claim_amount ≤ sum_assured
 *  #15 claim_status ∈ {Submitted, Under Review, Approved, Rejected}
 *  #16 incident_date ≤ claim_date
 *  #17 payment_amount ≤ approved_amount
 *  #18 documents must not be empty
 *
 * Business logic:
 *  #5  Claim only if policy is ACTIVE
 *  #6  Claim date within policy period
 *  #7  One active claim per incident (duplicate prevention)
 *  #8  Approved amount ≤ sum_assured − previous approved claims (over-claim prevention)
 *  #9  Payment only if claim_status = Approved
 *  #10 Claim cannot be modified after Approved/Rejected
 *
 * Data integrity:
 *  #11 policy_id must exist in Policies
 *  #12 No duplicate document entries in a claim
 *  #13 Assessment must exist before payment
 *
 * System performance:
 *  #15 claim_history capped at last 10 entries
 *
 * Real-world intelligence:
 *  #21 Fraud flag: claim_amount > 80% of sum_assured → mark suspicious
 *  #22 Hospital claim requires bill + report documents
 *  #24 Claim must be submitted within 30 days of incident
 *
 *  RBAC:
 *   - POLICYHOLDER: can submit claims for their own policies; view own claims only
 *   - AGENT/ADMIN: full access
 *  Session timeout checked on every action.
 */
public class ClaimForm extends JFrame {

    // Fraud threshold: flag if claim > this fraction of sum_assured.
    private static final double FRAUD_THRESHOLD = 0.80;
    // Submission deadline: incident must be within this many days of today.
    private static final int    SUBMISSION_DEADLINE_DAYS = 30;

    private JTextField  claimIdField, policyIdField, amountField,
                        incidentDateField, claimDateField, paymentAmountField;
    private JComboBox<String> statusBox;
    private JTextArea   documentsArea; // one "type:description" per line
    private JTable      table;
    private DefaultTableModel model;

    private MongoCollection<Document> claims;
    private MongoCollection<Document> policies;
    private MongoCollection<Document> assessors;

    public ClaimForm() {
        setTitle("Claims");
        setSize(820, 560);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        claims    = MongoDBConnection.getDatabase().getCollection("Claims");
        policies  = MongoDBConnection.getDatabase().getCollection("Policies");
        assessors = MongoDBConnection.getDatabase().getCollection("ClaimAssessors");

        // ── Row 1 ────────────────────────────────────────────────────────
        addLabel("Claim ID",             20,  5);
        addLabel("Policy ID",           140,  5);
        addLabel("Amount",              260,  5);
        addLabel("Incident (yyyy-MM-dd)",370,  5);
        addLabel("Claim Date (yyyy-MM-dd)",520, 5);

        claimIdField      = tf(20,  22, 110); add(claimIdField);
        policyIdField     = tf(140, 22, 110); add(policyIdField);
        amountField       = tf(260, 22, 100); add(amountField);
        incidentDateField = tf(370, 22, 140); add(incidentDateField);
        claimDateField    = tf(520, 22, 140); add(claimDateField);

        // ── Row 2 ────────────────────────────────────────────────────────
        addLabel("Status",              20, 55);
        addLabel("Payment Amount",     150, 55);
        addLabel("Documents (type:desc, one per line)", 310, 55);

        statusBox = new JComboBox<>(new String[]{
                "Submitted", "Under Review", "Approved", "Rejected"});
        statusBox.setBounds(20, 72, 120, 25); add(statusBox);

        paymentAmountField = tf(150, 72, 140); add(paymentAmountField);

        documentsArea = new JTextArea("Bill:Invoice\nReport:MedicalReport");
        documentsArea.setLineWrap(true);
        JScrollPane docScroll = new JScrollPane(documentsArea);
        docScroll.setBounds(310, 72, 460, 60); add(docScroll);

        // ── Buttons ──────────────────────────────────────────────────────
        JButton insert  = new JButton("Submit Claim"); insert.setBounds(20,  145, 120, 28); add(insert);
        JButton view    = new JButton("View");          view.setBounds(150,  145, 80,  28); add(view);
        JButton update  = new JButton("Update Status"); update.setBounds(240, 145, 120, 28); add(update);
        JButton pay     = new JButton("Process Payment");pay.setBounds(370,  145, 140, 28); add(pay);

        // Only ADMIN/AGENT can update status and process payment.
        boolean agentOrAdmin = SessionManager.isAgent();
        update.setEnabled(agentOrAdmin);
        pay.setEnabled(agentOrAdmin);

        // ── Table ────────────────────────────────────────────────────────
        model = new DefaultTableModel(
                new String[]{"Claim ID","Policy ID","Amount","Status",
                        "Incident","Claim Date","Suspicious"}, 0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 185, 760, 300);
        add(sp);

        insert.addActionListener(e -> insertClaim());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateStatus());
        pay.addActionListener(e -> processPayment());

        setVisible(true);
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private JTextField tf(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); return f;
    }
    private void addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 200, 15); add(l);
    }

    // ── Validation for Insert ─────────────────────────────────────────────

    private boolean validateInsert(Document policy) {
        String claimId     = claimIdField.getText().trim();
        String policyId    = policyIdField.getText().trim();
        String amtStr      = amountField.getText().trim();
        String incidentStr = incidentDateField.getText().trim();
        String claimDateStr= claimDateField.getText().trim();
        String docsRaw     = documentsArea.getText().trim();

        // Basic blank checks.
        if (ValidationUtil.isBlank(claimId) || ValidationUtil.isBlank(policyId)) {
            ValidationUtil.error(this, "Claim ID and Policy ID are required."); return false;
        }
        // Constraint #13: claim_id unique.
        if (claims.find(new Document("claim_id", claimId)).first() != null) {
            ValidationUtil.error(this, "Claim ID '" + claimId + "' already exists."); return false;
        }
        // Business logic #5: policy must be ACTIVE.
        String policyStatus = policy.getString("policy_status");
        if (!"Active".equals(policyStatus)) {
            ValidationUtil.error(this, "Claims can only be submitted against an ACTIVE policy. Current status: " + policyStatus);
            return false;
        }
        // Claim amount.
        double claimAmount = ValidationUtil.parseDoubleSafe(amtStr);
        if (claimAmount <= 0) {
            ValidationUtil.error(this, "Claim amount must be a positive number."); return false;
        }
        // Constraint #14: claim_amount ≤ sum_assured.
        double sumAssured = ((Number) policy.get("sum_assured")).doubleValue();
        if (claimAmount > sumAssured) {
            ValidationUtil.error(this, "Claim amount (" + claimAmount +
                    ") exceeds Sum Assured (" + sumAssured + ")."); return false;
        }
        // Dates.
        java.util.Date incidentDate = ValidationUtil.parseDateSafe(incidentStr);
        java.util.Date claimDate    = ValidationUtil.parseDateSafe(claimDateStr);
        if (incidentDate == null || claimDate == null) {
            ValidationUtil.error(this, "Dates must be in yyyy-MM-dd format."); return false;
        }
        // Constraint #16: incident_date ≤ claim_date.
        if (incidentDate.after(claimDate)) {
            ValidationUtil.error(this, "Incident date must be on or before Claim date."); return false;
        }
        // Business logic #6: claim_date within policy period.
        java.util.Date policyStart = ValidationUtil.parseDateSafe(policy.getString("policy_start_date"));
        java.util.Date policyEnd   = ValidationUtil.parseDateSafe(policy.getString("policy_end_date"));
        if (policyStart != null && policyEnd != null) {
            if (claimDate.before(policyStart) || claimDate.after(policyEnd)) {
                ValidationUtil.error(this, "Claim date must fall within the policy period (" +
                        policy.getString("policy_start_date") + " to " +
                        policy.getString("policy_end_date") + ")."); return false;
            }
        }
        // Constraint #24: submission within 30 days of incident.
        long diffDays = (claimDate.getTime() - incidentDate.getTime()) / (1000 * 60 * 60 * 24);
        if (diffDays > SUBMISSION_DEADLINE_DAYS) {
            ValidationUtil.error(this, "Claim must be submitted within " + SUBMISSION_DEADLINE_DAYS +
                    " days of the incident. Gap found: " + diffDays + " days."); return false;
        }
        // Business logic #7: no existing active claim for same incident on same policy.
        Document dupClaim = claims.find(new Document("policy_id", policyId)
                .append("incident_date", incidentStr)
                .append("claim_status", new Document("$nin",
                        Arrays.asList("Rejected")))).first();
        if (dupClaim != null) {
            ValidationUtil.error(this, "An active claim already exists for this incident date and policy."); return false;
        }
        // Business logic #8: remaining sum_assured after previous approved claims.
        double previousApproved = 0;
        for (Document prev : claims.find(new Document("policy_id", policyId)
                .append("claim_status", "Approved"))) {
            Object approvedAmt = prev.get("approved_amount");
            if (approvedAmt instanceof Number) previousApproved += ((Number) approvedAmt).doubleValue();
        }
        double remaining = sumAssured - previousApproved;
        if (claimAmount > remaining) {
            ValidationUtil.error(this, "Claim amount (" + claimAmount +
                    ") exceeds remaining coverage (" + remaining +
                    "). Previous approved claims total: " + previousApproved); return false;
        }
        // Data integrity #18: documents must not be empty.
        if (ValidationUtil.isBlank(docsRaw)) {
            ValidationUtil.error(this, "At least one supporting document is required."); return false;
        }
        // Constraint #22: Hospital claim type requires 'Bill' and 'Report'.
        String policyType = policy.getString("policy_type");
        if (policyType != null && policyType.equalsIgnoreCase("Hospital")) {
            boolean hasBill   = docsRaw.toLowerCase().contains("bill");
            boolean hasReport = docsRaw.toLowerCase().contains("report");
            if (!hasBill || !hasReport) {
                ValidationUtil.error(this, "Hospital claims require both a Bill and a Report document."); return false;
            }
        }
        return true;
    }

    // ── Build document list ───────────────────────────────────────────────

    /**
     * Data integrity #12: detect duplicate document types before building list.
     */
    private List<Document> buildDocumentList(String raw) {
        List<Document> list = new ArrayList<>();
        Set<String>    seen = new HashSet<>();
        for (String line : raw.split("\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split(":", 2);
            String docType = parts[0].trim().toLowerCase();
            if (seen.contains(docType)) {
                ValidationUtil.warn(this, "Duplicate document type '" + parts[0].trim() +
                        "' detected and skipped.");
                continue;
            }
            seen.add(docType);
            String desc = parts.length > 1 ? parts[1].trim() : "";
            list.add(new Document("type", parts[0].trim()).append("description", desc));
        }
        return list;
    }

    // ── CRUD ──────────────────────────────────────────────────────────────

    void insertClaim() {
        if (checkTimeout()) return;
        String policyId = policyIdField.getText().trim();
        if (ValidationUtil.isBlank(policyId)) {
            ValidationUtil.error(this, "Policy ID is required."); return;
        }
        // Data integrity #11: policy must exist.
        Document policy = policies.find(new Document("policy_id", policyId)).first();
        if (policy == null) {
            ValidationUtil.error(this, "Policy ID '" + policyId + "' does not exist."); return;
        }
        // RBAC: POLICYHOLDER can only claim on their own policies.
        if (SessionManager.isPolicyholder()) {
            String policyHolderId = policy.getString("policyholder_id");
            if (!SessionManager.getPolicyholderId().equals(policyHolderId)) {
                ValidationUtil.error(this, "You can only submit claims for your own policies."); return;
            }
        }
        if (!validateInsert(policy)) return;

        double claimAmount = ValidationUtil.parseDoubleSafe(amountField.getText());
        double sumAssured  = ((Number) policy.get("sum_assured")).doubleValue();
        boolean suspicious = claimAmount > (FRAUD_THRESHOLD * sumAssured);

        List<Document> docs = buildDocumentList(documentsArea.getText().trim());
        if (docs.isEmpty()) {
            ValidationUtil.error(this, "No valid documents parsed. Each line must be: type:description"); return;
        }

        Document claim = new Document("claim_id",      claimIdField.getText().trim())
                .append("policy_id",       policyIdField.getText().trim())
                .append("claim_amount",    claimAmount)
                .append("claim_status",    "Submitted")
                .append("incident_date",   incidentDateField.getText().trim())
                .append("claim_date",      claimDateField.getText().trim())
                .append("documents",       docs)
                .append("suspicious_flag", suspicious)   // Constraint #21
                .append("claim_history",   new ArrayList<>(Arrays.asList(
                        new Document("status", "Submitted")
                                .append("timestamp", new Date().toString()))));

        claims.insertOne(claim);

        String msg = "Claim submitted successfully.";
        if (suspicious) {
            msg += "\n⚠ WARNING: This claim amount is unusually high (>80% of sum assured) and has been flagged for review.";
        }
        ValidationUtil.info(this, msg);
        loadData();
    }

    void loadData() {
        if (checkTimeout()) return;
        model.setRowCount(0);

        Document filter = new Document();
        // RBAC: POLICYHOLDER sees only their own claims.
        if (SessionManager.isPolicyholder()) {
            // Find all policy IDs belonging to this policyholder.
            List<String> myPolicyIds = new ArrayList<>();
            for (Document p : policies.find(
                    new Document("policyholder_id", SessionManager.getPolicyholderId()))) {
                myPolicyIds.add(p.getString("policy_id"));
            }
            filter.append("policy_id", new Document("$in", myPolicyIds));
        }

        for (Document d : claims.find(filter)) {
            model.addRow(new Object[]{
                    d.getString("claim_id"),
                    d.getString("policy_id"),
                    d.get("claim_amount"),
                    d.getString("claim_status"),
                    d.getString("incident_date"),
                    d.getString("claim_date"),
                    Boolean.TRUE.equals(d.getBoolean("suspicious_flag")) ? "⚠ YES" : "No"
            });
        }
    }

    /**
     * Update claim status.
     * Constraint #10: cannot modify after Approved/Rejected.
     * Performance #15: cap claim_history at 10 entries.
     */
    void updateStatus() {
        if (checkTimeout()) return;
        String claimId = claimIdField.getText().trim();
        if (ValidationUtil.isBlank(claimId)) {
            ValidationUtil.error(this, "Enter the Claim ID to update."); return;
        }
        Document claim = claims.find(new Document("claim_id", claimId)).first();
        if (claim == null) {
            ValidationUtil.warn(this, "No claim found with ID '" + claimId + "'."); return;
        }
        // Constraint #10: immutable after terminal status.
        String currentStatus = claim.getString("claim_status");
        if ("Approved".equals(currentStatus) || "Rejected".equals(currentStatus)) {
            ValidationUtil.error(this, "Claim '" + claimId + "' is already " + currentStatus +
                    " and cannot be modified."); return;
        }
        String newStatus = (String) statusBox.getSelectedItem();
        // Constraint #15: validate status value.
        List<String> validStatuses = Arrays.asList("Submitted","Under Review","Approved","Rejected");
        if (!validStatuses.contains(newStatus)) {
            ValidationUtil.error(this, "Invalid status."); return;
        }
        // Build history entry; cap at 10 (performance constraint #15).
        @SuppressWarnings("unchecked")
        List<Document> history = (List<Document>) claim.get("claim_history");
        if (history == null) history = new ArrayList<>();
        history.add(new Document("status", newStatus).append("timestamp", new Date().toString()));
        if (history.size() > 10) history = history.subList(history.size() - 10, history.size());

        Document set = new Document("claim_status", newStatus).append("claim_history", history);
        if ("Approved".equals(newStatus)) {
            set.append("approved_amount", claim.get("claim_amount"));
        }
        claims.updateOne(new Document("claim_id", claimId), new Document("$set", set));
        ValidationUtil.info(this, "Claim status updated to '" + newStatus + "'.");
        loadData();
    }

    /**
     * Process payment.
     * Constraint #9:  payment only if status = Approved.
     * Constraint #17: payment_amount ≤ approved_amount.
     * Data integrity #14: assessment must exist before payment.
     */
    void processPayment() {
        if (checkTimeout()) return;
        String claimId  = claimIdField.getText().trim();
        String payStr   = paymentAmountField.getText().trim();
        if (ValidationUtil.isBlank(claimId)) {
            ValidationUtil.error(this, "Enter the Claim ID for payment."); return;
        }
        Document claim = claims.find(new Document("claim_id", claimId)).first();
        if (claim == null) {
            ValidationUtil.warn(this, "No claim found with ID '" + claimId + "'."); return;
        }
        // Constraint #9.
        if (!"Approved".equals(claim.getString("claim_status"))) {
            ValidationUtil.error(this, "Payment can only be processed for APPROVED claims."); return;
        }
        // Data integrity #14: at least one assessor must be assigned.
        Document assessment = MongoDBConnection.getDatabase()
                .getCollection("ClaimAssessments")
                .find(new Document("claim_id", claimId)).first();
        if (assessment == null) {
            ValidationUtil.error(this, "No assessment found for this claim. " +
                    "An assessment must be completed before payment can be processed."); return;
        }
        // Constraint #17.
        double payAmt = ValidationUtil.parseDoubleSafe(payStr);
        if (payAmt <= 0) {
            ValidationUtil.error(this, "Payment amount must be positive."); return;
        }
        Object approvedObj = claim.get("approved_amount");
        double approvedAmt = approvedObj instanceof Number ? ((Number) approvedObj).doubleValue() : 0;
        if (payAmt > approvedAmt) {
            ValidationUtil.error(this, "Payment amount (" + payAmt +
                    ") exceeds Approved amount (" + approvedAmt + ")."); return;
        }
        claims.updateOne(new Document("claim_id", claimId),
                new Document("$set", new Document("payment_amount", payAmt)
                        .append("payment_date", new Date().toString())));
        ValidationUtil.info(this, "Payment of " + payAmt + " processed for claim '" + claimId + "'.");
        loadData();
    }

    private boolean checkTimeout() {
        if (SessionManager.checkTimeout()) {
            ValidationUtil.warn(this, "Session timed out. Please log in again.");
            dispose(); SessionManager.logout(); new LoginForm(); return true;
        }
        return false;
    }
}
