package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * ClaimPaymentForm — CRUD interface for the ClaimPayments collection.
 *
 * This is distinct from PremiumPayments:
 *   PremiumPayments = policyholder paying the insurer (inbound)
 *   ClaimPayments   = insurer paying the policyholder/provider (outbound settlement)
 *
 * Applied Constraints:
 *  C-CP1 : claim_payment_id must be unique (unique index)
 *  C-CP2 : claim_id must reference an existing, Approved claim (referential + business rule)
 *  C-CP3 : payment_amount must be > 0 and ≤ claim's claim_amount
 *  C-CP4 : payment_method ∈ {NEFT, RTGS, Cheque, UPI, Cash}
 *  C-CP5 : Only one settlement payment per claim (prevent duplicate payouts)
 *  C-CP6 : payment_date is auto-stamped on insert (not user-editable)
 *
 * NoSQL Pattern:
 *  - ClaimPayments stored in a standalone collection for financial audit trail.
 *  - On insert, a payment_summary sub-document is pushed into the Claims
 *    document (dual-write), so a single Claims fetch returns full settlement info.
 *  - Compound index on {claim_id, payment_method} for finance queries.
 */
public class ClaimPaymentForm extends JFrame {

    private static final String[] PAYMENT_METHODS  = {"NEFT", "RTGS", "Cheque", "UPI", "Cash"};
    private static final String[] PAYMENT_STATUSES = {"Pending", "Processed", "Failed"};

    private JTextField paymentId, claimId, paymentAmount, referenceNo, payeeName;
    private JComboBox<String> methodBox, statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> claimCollection;

    public ClaimPaymentForm() {
        setTitle("Claim Payments (Settlement)");
        setSize(740, 510);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection      = MongoDBConnection.getDatabase().getCollection("ClaimPayments");
        claimCollection = MongoDBConnection.getDatabase().getCollection("Claims");

        // C-CP1: unique index on claim_payment_id
        collection.createIndex(new Document("claim_payment_id", 1), new IndexOptions().unique(true));
        // C-CP5: unique index on claim_id — only one payment per claim
        collection.createIndex(new Document("claim_id", 1), new IndexOptions().unique(true));
        // Compound index for finance queries
        collection.createIndex(new Document("claim_id", 1).append("payment_method", 1));

        // --- Labels & Fields ---
        addLabel("Payment ID:",      20,  20); paymentId     = addField(140,  20, 130);
        addLabel("Claim ID:",        20,  55); claimId       = addField(140,  55, 130);
        addLabel("Amount (₹):",      20,  90); paymentAmount = addField(140,  90, 110);
        addLabel("Payee Name:",      20, 125); payeeName     = addField(140, 125, 200);
        addLabel("Reference No:",    20, 160); referenceNo   = addField(140, 160, 170);
        addLabel("Method:",         420,  20);
        methodBox = new JComboBox<>(PAYMENT_METHODS);
        methodBox.setBounds(510, 20, 150, 25); add(methodBox);
        addLabel("Status:",         420,  55);
        statusBox = new JComboBox<>(PAYMENT_STATUSES);
        statusBox.setBounds(510, 55, 130, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  205, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 205, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 205, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 205, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 205, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Payment ID", "Claim ID", "Amount (₹)", "Payee", "Method", "Status", "Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 245, 690, 230);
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

        String cid    = claimId.getText().trim();
        int    payAmt = Integer.parseInt(paymentAmount.getText().trim());

        // C-CP2: claim must exist and be Approved
        Document claim = claimCollection.find(Filters.eq("claim_id", cid)).first();
        if (claim == null) {
            JOptionPane.showMessageDialog(this,
                    "Claim ID '" + cid + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (!"Approved".equals(claim.getString("claim_status"))) {
            JOptionPane.showMessageDialog(this,
                    "Payments can only be issued for Approved claims.\nCurrent status: "
                            + claim.getString("claim_status"),
                    "Business Rule Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // C-CP3: payment_amount ≤ claim_amount
        int claimAmt = claim.getInteger("claim_amount", 0);
        if (payAmt > claimAmt) {
            JOptionPane.showMessageDialog(this,
                    "Payment amount ₹" + payAmt
                            + " exceeds the approved claim amount ₹" + claimAmt + ".",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String payDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        String method  = (String) methodBox.getSelectedItem();
        String status  = (String) statusBox.getSelectedItem();

        Document doc = new Document("claim_payment_id", paymentId.getText().trim())
                .append("claim_id",       cid)
                .append("payment_amount", payAmt)
                .append("payee_name",     payeeName.getText().trim())
                .append("reference_no",   referenceNo.getText().trim())
                .append("payment_method", method)
                .append("payment_status", status)
                .append("payment_date",   payDate);

        try {
            collection.insertOne(doc);

            // Dual-write: embed payment summary into Claims document
            Document summary = new Document("claim_payment_id", paymentId.getText().trim())
                    .append("payment_amount", payAmt)
                    .append("payment_method", method)
                    .append("payment_status", status)
                    .append("payment_date",   payDate);
            claimCollection.updateOne(
                    Filters.eq("claim_id", cid),
                    Updates.set("payment_summary", summary)
            );

            JOptionPane.showMessageDialog(this, "Claim payment recorded successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this,
                    "Duplicate Payment ID or a payment for this claim already exists.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("claim_payment_id"),
                    d.getString("claim_id"),
                    d.getInteger("payment_amount"),
                    d.getString("payee_name"),
                    d.getString("payment_method"),
                    d.getString("payment_status"),
                    d.getString("payment_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(paymentId.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        Document existing = collection.find(
                Filters.eq("claim_payment_id", paymentId.getText().trim())).first();
        if (existing == null) {
            JOptionPane.showMessageDialog(this, "Payment ID not found.",
                    "Not Found", JOptionPane.ERROR_MESSAGE); return;
        }

        // Cannot modify a Processed payment
        if ("Processed".equals(existing.getString("payment_status"))) {
            JOptionPane.showMessageDialog(this,
                    "Cannot modify a payment that is already Processed.",
                    "Business Rule", JOptionPane.WARNING_MESSAGE); return;
        }

        String newStatus = (String) statusBox.getSelectedItem();
        collection.updateOne(
                Filters.eq("claim_payment_id", paymentId.getText().trim()),
                Updates.combine(
                        Updates.set("payment_status", newStatus),
                        Updates.set("reference_no",   referenceNo.getText().trim())
                )
        );

        // Sync status in embedded summary
        claimCollection.updateOne(
                Filters.eq("claim_id", claimId.getText().trim()),
                Updates.set("payment_summary.payment_status", newStatus)
        );

        JOptionPane.showMessageDialog(this, "Claim payment updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(paymentId.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete claim payment '" + paymentId.getText().trim() + "'?\n"
                + "This will also remove the payment summary from the linked claim.",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        // Remove embedded summary from the linked claim first
        Document existing = collection.find(
                Filters.eq("claim_payment_id", paymentId.getText().trim())).first();
        if (existing != null) {
            claimCollection.updateOne(
                    Filters.eq("claim_id", existing.getString("claim_id")),
                    Updates.unset("payment_summary")
            );
        }

        collection.deleteOne(Filters.eq("claim_payment_id", paymentId.getText().trim()));
        JOptionPane.showMessageDialog(this, "Claim payment deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(paymentId.getText(), "Payment"),
                Validator.validateId(claimId.getText(), "Claim"),
                Validator.validatePositiveInteger(paymentAmount.getText(), "Payment Amount"),
                Validator.validateNotEmpty(payeeName.getText(), "Payee Name"),
                Validator.validateNotEmpty(referenceNo.getText(), "Reference Number")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        paymentId    .setText(String.valueOf(model.getValueAt(row, 0)));
        claimId      .setText(String.valueOf(model.getValueAt(row, 1)));
        paymentAmount.setText(String.valueOf(model.getValueAt(row, 2)));
        payeeName    .setText(String.valueOf(model.getValueAt(row, 3)));
        String method = String.valueOf(model.getValueAt(row, 4));
        for (int i = 0; i < methodBox.getItemCount(); i++) {
            if (methodBox.getItemAt(i).equals(method)) { methodBox.setSelectedIndex(i); break; }
        }
        String status = String.valueOf(model.getValueAt(row, 5));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(status)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{paymentId, claimId, paymentAmount, payeeName, referenceNo})
            f.setText("");
        methodBox.setSelectedIndex(0);
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
