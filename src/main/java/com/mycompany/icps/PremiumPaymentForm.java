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
 * Why standalone (not only embedded in Policies)?
 *   The assignment schema embeds premium_payments[] inside each Policy document.
 *   That embedding is ideal when you want to fetch all premium history with a
 *   policy in one query. However, a standalone collection is also necessary for:
 *     • Finance/accounts team: "All premium payments received this month"
 *       — this spans ALL policies; you cannot do that efficiently from embedded arrays.
 *     • Due-date alerting: "Find all policies where next due premium is overdue"
 *     • Payment reversal / refund workflows need a single authoritative record.
 *     • Idempotency: transaction_id must be globally unique to prevent double-charging.
 *   This follows the pattern: "embed for reads, extract for writes and cross-cutting queries."
 *
 * Applied Constraints:
 *  CPP1 : payment_id must be unique (unique index)
 *  CPP2 : transaction_id must be unique (prevents double-charging, unique index)
 *  CPP3 : amount must equal the policy's premium_amount (enforced at insert)
 *  CPP4 : payment_status ∈ {Paid, Pending, Failed, Refunded}
 *  CPP5 : payment_mode ∈ {UPI, Net Banking, Cheque, Credit Card, Debit Card}
 *  CPP6 : Referenced policy_id must exist in Policies collection
 *
 * NoSQL Pattern:
 *  - Standalone with reference to Policies (policy_id FK).
 *  - Compound index on {policy_id, payment_date} for history queries.
 */
public class PremiumPaymentForm extends JFrame {

    private static final String[] PAYMENT_MODES    = {"UPI", "Net Banking", "Cheque", "Credit Card", "Debit Card"};
    private static final String[] PAYMENT_STATUSES = {"Paid", "Pending", "Failed", "Refunded"};

    private JTextField id, policyId, amount, transactionId;
    private JComboBox<String> modeBox, statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public PremiumPaymentForm() {
        setTitle("Premium Payments");
        setSize(740, 490);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("PremiumPayments");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // Unique indexes (CPP1, CPP2)
        collection.createIndex(new Document("payment_id",     1), new IndexOptions().unique(true));
        collection.createIndex(new Document("transaction_id", 1), new IndexOptions().unique(true));
        // Compound index: premium history per policy ordered by date
        collection.createIndex(new Document("policy_id", 1).append("payment_date", 1));

        // --- Labels & Fields ---
        addLabel("Payment ID:",     20,  20); id            = addField(145,  20, 120);
        addLabel("Policy ID:",      20,  55); policyId      = addField(145,  55, 120);
        addLabel("Amount (₹):",     20,  90); amount        = addField(145,  90, 100);
        JLabel amtHint = new JLabel("(must match policy premium)");
        amtHint.setBounds(255, 90, 200, 25); add(amtHint);
        addLabel("Transaction ID:", 20, 125); transactionId = addField(145, 125, 160);
        addLabel("Mode:",           20, 160);
        modeBox = new JComboBox<>(PAYMENT_MODES);
        modeBox.setBounds(145, 160, 150, 25); add(modeBox);
        addLabel("Status:",         20, 195);
        statusBox = new JComboBox<>(PAYMENT_STATUSES);
        statusBox.setBounds(145, 195, 130, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  230, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 230, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 230, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 230, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 230, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Payment ID", "Policy ID", "Amount", "Transaction ID", "Mode", "Status", "Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 268, 690, 195);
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

        String polId = policyId.getText().trim();

        // CPP6: policy must exist
        Document policy = policyCollection.find(Filters.eq("policy_id", polId)).first();
        if (policy == null) {
            JOptionPane.showMessageDialog(this,
                    "Policy ID '" + polId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // CPP3: amount must match policy's premium_amount
        int inputAmount   = Integer.parseInt(amount.getText().trim());
        int policyPremium = policy.getInteger("premium_amount", 0);
        if (inputAmount != policyPremium) {
            JOptionPane.showMessageDialog(this,
                    "Premium amount ₹" + inputAmount
                            + " does not match policy's premium amount ₹" + policyPremium + ".",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Document doc = new Document("payment_id",     id.getText().trim())
                .append("policy_id",      polId)
                .append("amount",         inputAmount)
                .append("transaction_id", transactionId.getText().trim())
                .append("payment_mode",   (String) modeBox.getSelectedItem())
                .append("payment_status", (String) statusBox.getSelectedItem())
                .append("payment_date",   new SimpleDateFormat("yyyy-MM-dd").format(new Date()));

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Premium payment recorded successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Payment ID or Transaction ID.",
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
                    d.getString("transaction_id"),
                    d.getString("payment_mode"),
                    d.getString("payment_status"),
                    d.getString("payment_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(id.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        collection.updateOne(
                Filters.eq("payment_id", id.getText().trim()),
                Updates.set("payment_status", (String) statusBox.getSelectedItem())
        );
        JOptionPane.showMessageDialog(this, "Premium payment status updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete premium payment '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("payment_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Premium payment deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Payment"),
                Validator.validateId(policyId.getText(), "Policy"),
                Validator.validatePositiveInteger(amount.getText(), "Premium Amount"),
                Validator.validateNotEmpty(transactionId.getText(), "Transaction ID")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id           .setText(String.valueOf(model.getValueAt(row, 0)));
        policyId     .setText(String.valueOf(model.getValueAt(row, 1)));
        amount       .setText(String.valueOf(model.getValueAt(row, 2)));
        transactionId.setText(String.valueOf(model.getValueAt(row, 3)));
        String mode = String.valueOf(model.getValueAt(row, 4));
        for (int i = 0; i < modeBox.getItemCount(); i++) {
            if (modeBox.getItemAt(i).equals(mode)) { modeBox.setSelectedIndex(i); break; }
        }
        String status = String.valueOf(model.getValueAt(row, 5));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(status)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, policyId, amount, transactionId}) f.setText("");
        modeBox.setSelectedIndex(0);
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 130, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
