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
 * PremiumPaymentForm — CRUD interface for the PremiumPayments collection.
 *
 * Applied Constraints:
 *  C-PP1 : payment_id must be unique (unique index)
 *  C-PP2 : policy_id must reference an existing policy (referential integrity)
 *  C-PP3 : amount must be a positive integer and must equal the policy's premium_amount
 *  C-PP4 : payment_status ∈ {Paid, Pending, Failed}
 *  C-PP5 : payment_mode ∈ {UPI, Net Banking, Credit Card, Debit Card, Cash}
 *  C-PP6 : payment_date is auto-stamped on insert (not user-editable)
 *
 * NoSQL Pattern:
 *  - Payments are stored in a standalone PremiumPayments collection for
 *    independent audit and query access.
 *  - On insert, the record is also pushed into the Policies document's
 *    premium_payments[] array (dual-write pattern) for single-query retrieval.
 *  - Compound index on {policy_id, payment_status} supports the query:
 *    "find all failed payments for a given policy".
 */
public class PremiumPaymentForm extends JFrame {

    private static final String[] PAYMENT_MODES   = {"UPI", "Net Banking", "Credit Card", "Debit Card", "Cash"};
    private static final String[] PAYMENT_STATUSES = {"Paid", "Pending", "Failed"};

    private JTextField paymentId, policyId, amount, transactionId;
    private JComboBox<String> modeBox, statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public PremiumPaymentForm() {
        setTitle("Premium Payments");
        setSize(720, 490);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("PremiumPayments");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // C-PP1: unique index on payment_id
        collection.createIndex(new Document("payment_id", 1), new IndexOptions().unique(true));
        // Compound index: {policy_id, payment_status} for filtered queries
        collection.createIndex(new Document("policy_id", 1).append("payment_status", 1));

        // --- Labels & Fields ---
        addLabel("Payment ID:",     20,  20); paymentId    = addField(140,  20, 120);
        addLabel("Policy ID:",      20,  55); policyId     = addField(140,  55, 120);
        addLabel("Amount (₹):",     20,  90); amount       = addField(140,  90, 100);
        addLabel("Transaction ID:", 20, 125); transactionId = addField(140, 125, 160);
        addLabel("Payment Mode:",   20, 160);
        modeBox = new JComboBox<>(PAYMENT_MODES);
        modeBox.setBounds(140, 160, 150, 25); add(modeBox);
        addLabel("Status:",        20, 195);
        statusBox = new JComboBox<>(PAYMENT_STATUSES);
        statusBox.setBounds(140, 195, 120, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  235, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 235, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 235, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 235, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 235, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Payment ID", "Policy ID", "Amount (₹)", "Mode", "Status", "Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 275, 670, 180);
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
        int    payAmt  = Integer.parseInt(amount.getText().trim());

        // C-PP2: policy must exist
        Document policy = policyCollection.find(Filters.eq("policy_id", polId)).first();
        if (policy == null) {
            JOptionPane.showMessageDialog(this,
                    "Policy ID '" + polId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // C-PP3: amount must equal the policy's premium_amount
        int premiumAmount = policy.getInteger("premium_amount", 0);
        if (payAmt != premiumAmount) {
            JOptionPane.showMessageDialog(this,
                    "Payment amount ₹" + payAmt
                            + " does not match the policy's premium amount ₹" + premiumAmount + ".",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String payDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        String mode    = (String) modeBox.getSelectedItem();
        String status  = (String) statusBox.getSelectedItem();

        Document doc = new Document("payment_id",     paymentId.getText().trim())
                .append("policy_id",      polId)
                .append("amount",         payAmt)
                .append("transaction_id", transactionId.getText().trim())
                .append("payment_mode",   mode)
                .append("payment_status", status)
                .append("payment_date",   payDate);

        try {
            collection.insertOne(doc);

            // Dual-write: push into Policies.premium_payments[] array
            Document embedded = new Document("payment_id",     paymentId.getText().trim())
                    .append("payment_date",   payDate)
                    .append("amount",         payAmt)
                    .append("payment_mode",   mode)
                    .append("payment_status", status);
            policyCollection.updateOne(
                    Filters.eq("policy_id", polId),
                    Updates.push("premium_payments", embedded)
            );

            JOptionPane.showMessageDialog(this, "Premium payment recorded successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Payment ID.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("payment_id"),
                    d.getString("policy_id"),
                    d.getInteger("amount"),
                    d.getString("payment_mode"),
                    d.getString("payment_status"),
                    d.getString("payment_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(paymentId.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        // Only status is updatable after creation (payment_date, amount are immutable)
        Document existing = collection.find(Filters.eq("payment_id", paymentId.getText().trim())).first();
        if (existing == null) {
            JOptionPane.showMessageDialog(this, "Payment ID not found.", "Not Found", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Prevent changing a Paid record
        if ("Paid".equals(existing.getString("payment_status"))) {
            JOptionPane.showMessageDialog(this,
                    "Cannot modify a payment that is already marked as Paid.",
                    "Business Rule", JOptionPane.WARNING_MESSAGE);
            return;
        }

        collection.updateOne(
                Filters.eq("payment_id", paymentId.getText().trim()),
                Updates.set("payment_status", (String) statusBox.getSelectedItem())
        );
        JOptionPane.showMessageDialog(this, "Payment status updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(paymentId.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete payment '" + paymentId.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("payment_id", paymentId.getText().trim()));
        JOptionPane.showMessageDialog(this, "Payment record deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(paymentId.getText(), "Payment"),
                Validator.validateId(policyId.getText(), "Policy"),
                Validator.validatePositiveInteger(amount.getText(), "Amount"),
                Validator.validateNotEmpty(transactionId.getText(), "Transaction ID")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        paymentId.setText(String.valueOf(model.getValueAt(row, 0)));
        policyId .setText(String.valueOf(model.getValueAt(row, 1)));
        amount   .setText(String.valueOf(model.getValueAt(row, 2)));
        String mode = String.valueOf(model.getValueAt(row, 3));
        for (int i = 0; i < modeBox.getItemCount(); i++) {
            if (modeBox.getItemAt(i).equals(mode)) { modeBox.setSelectedIndex(i); break; }
        }
        String status = String.valueOf(model.getValueAt(row, 4));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(status)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{paymentId, policyId, amount, transactionId}) f.setText("");
        modeBox  .setSelectedIndex(0);
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
