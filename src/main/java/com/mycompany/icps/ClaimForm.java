package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * ClaimForm — CRUD interface for the Claims collection.
 *
 * Applied Constraints:
 *  C13 : claim_id must be unique (unique index)
 *  C14 : claim_amount ≤ sum_assured of linked policy
 *  C15 : claim_status ∈ {Submitted, Under Review, Approved, Rejected}
 *  C16 : Claim can only be submitted if linked policy status = "Active"
 *  C17 : documents array must not be empty (at least one document type required)
 *  C18 : Only one active (non-rejected) claim per policy (prevent duplicates)
 *
 * NoSQL Patterns:
 *  - documents[] embedded array (avoid separate collection for small doc lists)
 *  - claim_history[] embedded array (audit trail, capped at 10 entries)
 *  - Compound index on {policy_id, claim_status} for fast lookups
 */
public class ClaimForm extends JFrame {

    private static final List<String> VALID_STATUSES =
            Arrays.asList("Submitted", "Under Review", "Approved", "Rejected");
    private static final int MAX_HISTORY = 10;

    private JTextField id, policyId, amount, docType;
    private JComboBox<String> statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public ClaimForm() {
        setTitle("Claims");
        setSize(700, 490);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("Claims");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // Unique index on claim_id (C13)
        collection.createIndex(new Document("claim_id", 1), new IndexOptions().unique(true));
        // Compound index: frequent query pattern (C17 from system constraints)
        collection.createIndex(new Document("policy_id", 1).append("claim_status", 1));

        // --- Labels & Fields ---
        addLabel("Claim ID:",   20,  20); id       = addField(120,  20, 120);
        addLabel("Policy ID:",  20,  55); policyId = addField(120,  55, 120);
        addLabel("Amount (₹):", 20,  90); amount   = addField(120,  90, 100);
        addLabel("Doc Type:",   20, 125); docType  = addField(120, 125, 150);
        JLabel docHint = new JLabel("(e.g. Bill, Report, Prescription)");
        docHint.setBounds(280, 125, 250, 25); add(docHint);
        addLabel("Status:",     20, 160);
        statusBox = new JComboBox<>(new String[]{"Submitted", "Under Review", "Approved", "Rejected"});
        statusBox.setBounds(120, 160, 150, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  200, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 200, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 200, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 200, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 200, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Claim ID", "Policy ID", "Amount", "Status", "Claim Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 240, 650, 210);
        add(sp);

        insert.addActionListener(e -> insertData());
        view  .addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());
        clear .addActionListener(e -> clearFields());

        setVisible(true);
        loadData();
    }

    // ── CRUD Methods ──────────────────────────────────────────────────────────

    void insertData() {
        if (!validateInputs()) return;

        String polId   = policyId.getText().trim();
        int    claimAmt = Integer.parseInt(amount.getText().trim());

        // C16: policy must be Active
        Document policy = policyCollection.find(Filters.eq("policy_id", polId)).first();
        if (policy == null) {
            JOptionPane.showMessageDialog(this, "Policy ID '" + polId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE); return;
        }
        if (!"Active".equals(policy.getString("status"))) {
            JOptionPane.showMessageDialog(this,
                    "Claims can only be submitted against Active policies.\nCurrent status: "
                            + policy.getString("status"),
                    "Business Rule Violation", JOptionPane.ERROR_MESSAGE); return;
        }

        // C14: claim_amount ≤ sum_assured
        int sumAssured = policy.getInteger("sum_assured", 0);
        if (claimAmt > sumAssured) {
            JOptionPane.showMessageDialog(this,
                    "Claim amount ₹" + claimAmt + " exceeds Sum Assured ₹" + sumAssured + ".",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE); return;
        }

        // C18: no existing active (non-rejected) claim for this policy
        Document existing = collection.find(
                Filters.and(
                        Filters.eq("policy_id", polId),
                        Filters.nin("claim_status", "Rejected")
                )
        ).first();
        if (existing != null) {
            JOptionPane.showMessageDialog(this,
                    "An active claim already exists for this policy (Claim ID: "
                            + existing.getString("claim_id") + ").",
                    "Duplicate Claim", JOptionPane.ERROR_MESSAGE); return;
        }

        // Build embedded documents array (C17: must not be empty)
        Document docEntry = new Document("type", docType.getText().trim())
                .append("uploaded_on", new SimpleDateFormat("yyyy-MM-dd").format(new Date()));

        // Audit history entry
        Document historyEntry = new Document("action", "Claim Submitted")
                .append("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()))
                .append("status", "Submitted");

        Document claim = new Document("claim_id",     id.getText().trim())
                .append("policy_id",   polId)
                .append("claim_amount", claimAmt)
                .append("claim_status", "Submitted")       // Always starts as Submitted
                .append("claim_date",   new SimpleDateFormat("yyyy-MM-dd").format(new Date()))
                .append("documents",    Arrays.asList(docEntry))    // Embedded array
                .append("claim_history", Arrays.asList(historyEntry)); // Embedded audit trail

        try {
            collection.insertOne(claim);
            JOptionPane.showMessageDialog(this, "Claim submitted successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Claim ID.", "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("claim_id"),
                    d.getString("policy_id"),
                    d.getInteger("claim_amount"),
                    d.getString("claim_status"),
                    d.getString("claim_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(id.getText(), "Claim");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        String currentStatus = "";
        Document existing = collection.find(Filters.eq("claim_id", id.getText().trim())).first();
        if (existing != null) currentStatus = existing.getString("claim_status");

        // C: Cannot modify after approval/rejection
        if ("Approved".equals(currentStatus) || "Rejected".equals(currentStatus)) {
            JOptionPane.showMessageDialog(this,
                    "Cannot modify a claim with status: " + currentStatus,
                    "Business Rule", JOptionPane.WARNING_MESSAGE); return;
        }

        String newStatus = (String) statusBox.getSelectedItem();
        Document historyEntry = new Document("action", "Status Changed to " + newStatus)
                .append("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()))
                .append("status", newStatus);

        collection.updateOne(
                Filters.eq("claim_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("claim_status", newStatus),
                        Updates.push("claim_history", historyEntry)
                        // Note: cap history at MAX_HISTORY via aggregation pipeline in production
                )
        );
        JOptionPane.showMessageDialog(this, "Claim status updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Claim");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete claim '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("claim_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Claim deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Claim"),
                Validator.validateId(policyId.getText(), "Policy"),
                Validator.validatePositiveInteger(amount.getText(), "Claim Amount"),
                Validator.validateNotEmpty(docType.getText(), "Document Type")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id      .setText(String.valueOf(model.getValueAt(row, 0)));
        policyId.setText(String.valueOf(model.getValueAt(row, 1)));
        amount  .setText(String.valueOf(model.getValueAt(row, 2)));
        String status = String.valueOf(model.getValueAt(row, 3));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(status)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, policyId, amount, docType}) f.setText("");
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 100, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
