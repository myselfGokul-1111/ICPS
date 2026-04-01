package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.Arrays;
import java.util.List;

/**
 * PolicyForm — CRUD interface for the Policies collection.
 *
 * Applied Constraints:
 *  C7  : policy_id must be unique (unique index)
 *  C8  : premium_amount > 0
 *  C9  : sum_assured > premium_amount
 *  C10 : policy_status ∈ {Active, Expired, Cancelled}
 *  C11 : Referenced policyholder_id must exist in Policyholders
 *  C12 : Referenced agent_id must exist in Agents (NEW — referential integrity)
 *
 * Embedded sub-document: agent{agent_id, name} — snapshot of agent at time of
 *   policy creation. The standalone Agents collection is the source of truth;
 *   the embedded snapshot avoids a join on every policy read. agent_id is
 *   validated against the Agents collection before insertion.
 * Standalone Nominees collection handles nominee CRUD separately (NomineeForm).
 * Standalone PremiumPayments collection handles payment CRUD (PremiumPaymentForm).
 */
public class PolicyForm extends JFrame {

    private static final List<String> VALID_STATUSES =
            Arrays.asList("Active", "Expired", "Cancelled");

    private JTextField id, holderId, type, premium, sumAssured, agentId, agentName;
    private JComboBox<String> statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> phCollection;
    private MongoCollection<Document> agentCollection;

    public PolicyForm() {
        setTitle("Policies");
        setSize(700, 520);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection  = MongoDBConnection.getDatabase().getCollection("Policies");
        phCollection    = MongoDBConnection.getDatabase().getCollection("Policyholders");
        agentCollection = MongoDBConnection.getDatabase().getCollection("Agents");

        // Unique index on policy_id (C7)
        collection.createIndex(new Document("policy_id", 1), new IndexOptions().unique(true));
        // Compound index for frequent query pattern: status + holder
        collection.createIndex(new Document("policyholder_id", 1).append("status", 1));

        // --- Labels & Fields ---
        addLabel("Policy ID:",   20,  20); id        = addField(120,  20, 120);
        addLabel("Holder ID:",   20,  55); holderId  = addField(120,  55, 120);
        addLabel("Type:",        20,  90); type      = addField(120,  90, 140);
        addLabel("Premium (₹):", 20, 125); premium   = addField(120, 125, 100);
        addLabel("Sum Assured:", 20, 160); sumAssured= addField(120, 160, 100);
        addLabel("Agent ID:",   280,  20); agentId   = addField(380,  20, 100);
        addLabel("Agent Name:", 280,  55); agentName = addField(380,  55, 140);
        addLabel("Status:",     280,  90);
        statusBox = new JComboBox<>(new String[]{"Active", "Expired", "Cancelled"});
        statusBox.setBounds(380, 90, 120, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  200, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 200, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 200, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 200, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 200, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Policy ID","Holder ID","Type","Premium","Sum Assured","Status"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 240, 650, 240);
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

        // C11: referenced policyholder must exist
        if (phCollection.find(Filters.eq("policyholder_id", holderId.getText().trim())).first() == null) {
            JOptionPane.showMessageDialog(this,
                    "Policyholder ID '" + holderId.getText().trim() + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // C12: referenced agent must exist in Agents collection
        String aId = agentId.getText().trim();
        Document agentDoc = agentCollection.find(Filters.eq("agent_id", aId)).first();
        if (!aId.isEmpty() && agentDoc == null) {
            JOptionPane.showMessageDialog(this,
                    "Agent ID '" + aId + "' does not exist in Agents collection.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Embedded agent sub-document — snapshot for fast policy reads;
        // agent_id validated above against standalone Agents collection
        Document agent = new Document("agent_id",   agentId.getText().trim())
                .append("name", agentName.getText().trim());

        Document policy = new Document("policy_id",       id.getText().trim())
                .append("policyholder_id", holderId.getText().trim())
                .append("policy_type",     type.getText().trim())
                .append("premium_amount",  Integer.parseInt(premium.getText().trim()))
                .append("sum_assured",     Integer.parseInt(sumAssured.getText().trim()))
                .append("status",          (String) statusBox.getSelectedItem())
                .append("agent",           agent);      // Embedded

        try {
            collection.insertOne(policy);
            JOptionPane.showMessageDialog(this, "Policy inserted successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Policy ID.", "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("policy_id"),
                    d.getString("policyholder_id"),
                    d.getString("policy_type"),
                    d.getInteger("premium_amount"),
                    d.getInteger("sum_assured"),
                    d.getString("status")
            });
        }
    }

    void updateData() {
        if (!validateInputs()) return;

        collection.updateOne(
                Filters.eq("policy_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("policy_type",    type.getText().trim()),
                        Updates.set("premium_amount", Integer.parseInt(premium.getText().trim())),
                        Updates.set("sum_assured",    Integer.parseInt(sumAssured.getText().trim())),
                        Updates.set("status",         (String) statusBox.getSelectedItem())
                )
        );
        JOptionPane.showMessageDialog(this, "Policy updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Policy");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete policy '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("policy_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Policy deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        String premStr = premium.getText().trim();
        String sumStr  = sumAssured.getText().trim();

        String premErr = Validator.validatePositiveInteger(premStr, "Premium Amount");
        String sumErr  = Validator.validatePositiveInteger(sumStr,  "Sum Assured");

        // C9: sum_assured > premium_amount (only validate if both parse cleanly)
        if (premErr == null && sumErr == null) {
            int p = Integer.parseInt(premStr);
            int s = Integer.parseInt(sumStr);
            if (s <= p) sumErr = "Sum Assured must be greater than Premium Amount.";
        }

        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Policy"),
                Validator.validateId(holderId.getText(), "Policyholder"),
                Validator.validateNotEmpty(type.getText(), "Policy Type"),
                premErr, sumErr
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id        .setText(String.valueOf(model.getValueAt(row, 0)));
        holderId  .setText(String.valueOf(model.getValueAt(row, 1)));
        type      .setText(String.valueOf(model.getValueAt(row, 2)));
        premium   .setText(String.valueOf(model.getValueAt(row, 3)));
        sumAssured.setText(String.valueOf(model.getValueAt(row, 4)));
        String status = String.valueOf(model.getValueAt(row, 5));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(status)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, holderId, type, premium, sumAssured, agentId, agentName})
            f.setText("");
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 110, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
