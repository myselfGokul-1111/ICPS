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
 * PaymentForm — CRUD interface for the Payments collection.
 *
 * Why standalone (not only embedded in Claims)?
 *   While a payment snapshot is embedded inside the Claim document for fast
 *   retrieval of claim details, a SEPARATE Payments collection is maintained
 *   for cross-cutting operational needs:
 *     • Finance team queries "all payments today / this month" across all claims
 *     • Payment gateway reconciliation — payment_id must be globally unique
 *     • Audit trail independent of claim lifecycle
 *   This is a controlled denormalization: the embedded copy inside Claims is the
 *   "read-side" cache; this collection is the authoritative "write-side" record.
 *
 * Applied Constraints:
 *  CP1 : payment_id must be unique (unique index)
 *  CP2 : payment_amount must be > 0
 *  CP3 : payment_status ∈ {Pending, Processing, Completed, Failed}
 *  CP4 : payment_mode ∈ {UPI, Bank Transfer, Cheque, NEFT, RTGS}
 *  CP5 : Referenced claim_id must exist in Claims collection
 *
 * NoSQL Pattern:
 *  - Standalone collection with reference to Claims (claim_id FK)
 *  - Indexed on claim_id and payment_date for common reporting queries
 */
public class PaymentForm extends JFrame {

    private static final String[] PAYMENT_MODES   = {"UPI", "Bank Transfer", "Cheque", "NEFT", "RTGS"};
    private static final String[] PAYMENT_STATUSES = {"Pending", "Processing", "Completed", "Failed"};

    private JTextField id, claimId, amount, transactionRef;
    private JComboBox<String> modeBox, statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> claimCollection;

    public PaymentForm() {
        setTitle("Payments");
        setSize(720, 490);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection      = MongoDBConnection.getDatabase().getCollection("Payments");
        claimCollection = MongoDBConnection.getDatabase().getCollection("Claims");

        // Unique index on payment_id (CP1)
        collection.createIndex(new Document("payment_id", 1), new IndexOptions().unique(true));
        // Index on claim_id: retrieve all payments for a claim
        collection.createIndex(new Document("claim_id", 1));
        // Index on payment_date: monthly finance reports
        collection.createIndex(new Document("payment_date", 1));

        // --- Labels & Fields ---
        addLabel("Payment ID:",    20,  20); id             = addField(140,  20, 120);
        addLabel("Claim ID:",      20,  55); claimId        = addField(140,  55, 120);
        addLabel("Amount (₹):",    20,  90); amount         = addField(140,  90, 100);
        addLabel("Transaction Ref:",20,125); transactionRef = addField(155, 125, 160);
        addLabel("Mode:",          20, 160);
        modeBox = new JComboBox<>(PAYMENT_MODES);
        modeBox.setBounds(140, 160, 140, 25); add(modeBox);
        addLabel("Status:",        20, 195);
        statusBox = new JComboBox<>(PAYMENT_STATUSES);
        statusBox.setBounds(140, 195, 140, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  230, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 230, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 230, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 230, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 230, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Payment ID", "Claim ID", "Amount", "Mode", "Status", "Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 268, 670, 190);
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

        // CP5: claim_id must exist
        String cId = claimId.getText().trim();
        if (claimCollection.find(Filters.eq("claim_id", cId)).first() == null) {
            JOptionPane.showMessageDialog(this,
                    "Claim ID '" + cId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Business rule: claim must be Approved before payment
        Document claim = claimCollection.find(Filters.eq("claim_id", cId)).first();
        if (!"Approved".equals(claim.getString("claim_status"))) {
            JOptionPane.showMessageDialog(this,
                    "Payments can only be created for Approved claims.\nCurrent status: "
                            + claim.getString("claim_status"),
                    "Business Rule Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Document doc = new Document("payment_id",      id.getText().trim())
                .append("claim_id",        cId)
                .append("payment_amount",  Integer.parseInt(amount.getText().trim()))
                .append("transaction_ref", transactionRef.getText().trim())
                .append("payment_mode",    (String) modeBox.getSelectedItem())
                .append("payment_status",  (String) statusBox.getSelectedItem())
                .append("payment_date",    new SimpleDateFormat("yyyy-MM-dd").format(new Date()));

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Payment record inserted successfully.");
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
                    d.getString("claim_id"),
                    d.getInteger("payment_amount"),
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
                Updates.combine(
                        Updates.set("payment_status", (String) statusBox.getSelectedItem()),
                        Updates.set("transaction_ref", transactionRef.getText().trim())
                )
        );
        JOptionPane.showMessageDialog(this, "Payment updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Payment");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete payment '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("payment_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Payment deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Payment"),
                Validator.validateId(claimId.getText(), "Claim"),
                Validator.validatePositiveInteger(amount.getText(), "Payment Amount")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id    .setText(String.valueOf(model.getValueAt(row, 0)));
        claimId.setText(String.valueOf(model.getValueAt(row, 1)));
        amount.setText(String.valueOf(model.getValueAt(row, 2)));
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
        for (JTextField f : new JTextField[]{id, claimId, amount, transactionRef}) f.setText("");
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
