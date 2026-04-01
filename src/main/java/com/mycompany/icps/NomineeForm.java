package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;

/**
 * NomineeForm — CRUD interface for the Nominees collection.
 *
 * Applied Constraints:
 *  C-N1 : nominee_id must be unique (unique index)
 *  C-N2 : name cannot be empty
 *  C-N3 : policy_id must reference an existing policy (referential integrity)
 *  C-N4 : percentage_share must be a positive integer (1–100)
 *  C-N5 : total percentage_share across all nominees of a policy must not exceed 100
 *  C-N6 : relationship cannot be empty
 *
 * NoSQL Pattern:
 *  - Nominees are stored as a standalone collection (not embedded in Policies)
 *    to allow independent CRUD management via this form.
 *  - They are also pushed into the Policies document's nominees[] array
 *    to support single-query retrieval of full policy details (dual-write pattern).
 *  - Indexed on policy_id for fast lookup of all nominees under a policy.
 */
public class NomineeForm extends JFrame {

    private static final String[] RELATIONSHIPS = {
        "Spouse", "Child", "Parent", "Sibling", "Guardian", "Other"
    };

    private JTextField nomineeId, name, policyId, percentage;
    private JComboBox<String> relationshipBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public NomineeForm() {
        setTitle("Nominees");
        setSize(700, 460);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("Nominees");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // C-N1: unique index on nominee_id
        collection.createIndex(new Document("nominee_id", 1), new IndexOptions().unique(true));
        // Index on policy_id for lookup pattern
        collection.createIndex(new Document("policy_id", 1));

        // --- Labels & Fields ---
        addLabel("Nominee ID:",   20,  20); nomineeId = addField(130,  20, 110);
        addLabel("Policy ID:",    20,  55); policyId  = addField(130,  55, 120);
        addLabel("Name:",         20,  90); name      = addField(130,  90, 200);
        addLabel("Relationship:", 20, 125);
        relationshipBox = new JComboBox<>(RELATIONSHIPS);
        relationshipBox.setBounds(130, 125, 150, 25); add(relationshipBox);
        addLabel("Share (%):",    20, 160); percentage = addField(130, 160, 80);
        JLabel hint = new JLabel("(1–100; total per policy ≤ 100)");
        hint.setBounds(220, 160, 220, 25); add(hint);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  200, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 200, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 200, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 200, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 200, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Nominee ID", "Policy ID", "Name", "Relationship", "Share (%)"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 240, 650, 180);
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
        int    share = Integer.parseInt(percentage.getText().trim());

        // C-N3: policy must exist
        if (policyCollection.find(Filters.eq("policy_id", polId)).first() == null) {
            JOptionPane.showMessageDialog(this,
                    "Policy ID '" + polId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // C-N5: sum of existing shares + new share must not exceed 100
        int existingTotal = getTotalShareForPolicy(polId);
        if (existingTotal + share > 100) {
            JOptionPane.showMessageDialog(this,
                    "Total nominee share for policy '" + polId + "' would exceed 100%.\n"
                            + "Currently allocated: " + existingTotal + "%.\n"
                            + "You can add at most: " + (100 - existingTotal) + "%.",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String rel = (String) relationshipBox.getSelectedItem();

        Document doc = new Document("nominee_id",   nomineeId.getText().trim())
                .append("policy_id",    polId)
                .append("name",         name.getText().trim())
                .append("relationship", rel)
                .append("percentage_share", share);

        try {
            collection.insertOne(doc);

            // Dual-write: push nominee into Policies.nominees[] array
            Document embedded = new Document("nominee_id",   nomineeId.getText().trim())
                    .append("name",         name.getText().trim())
                    .append("relationship", rel)
                    .append("percentage",   share);
            policyCollection.updateOne(
                    Filters.eq("policy_id", polId),
                    Updates.push("nominees", embedded)
            );

            JOptionPane.showMessageDialog(this, "Nominee added successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Nominee ID.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("nominee_id"),
                    d.getString("policy_id"),
                    d.getString("name"),
                    d.getString("relationship"),
                    d.getInteger("percentage_share")
            });
        }
    }

    void updateData() {
        if (!validateInputs()) return;

        String polId = policyId.getText().trim();
        String nid   = nomineeId.getText().trim();
        int    share = Integer.parseInt(percentage.getText().trim());

        // C-N5: compute total excluding the current nominee being updated
        int existingTotal = getTotalShareForPolicyExcluding(polId, nid);
        if (existingTotal + share > 100) {
            JOptionPane.showMessageDialog(this,
                    "Updated share would push total above 100% for policy '" + polId + "'.\n"
                            + "Other nominees hold: " + existingTotal + "%.",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String rel = (String) relationshipBox.getSelectedItem();

        collection.updateOne(
                Filters.eq("nominee_id", nid),
                Updates.combine(
                        Updates.set("name",             name.getText().trim()),
                        Updates.set("relationship",     rel),
                        Updates.set("percentage_share", share)
                )
        );
        JOptionPane.showMessageDialog(this, "Nominee updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(nomineeId.getText(), "Nominee");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete nominee '" + nomineeId.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("nominee_id", nomineeId.getText().trim()));
        JOptionPane.showMessageDialog(this, "Nominee deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Returns the sum of percentage_share for all nominees linked to a policy.
     */
    private int getTotalShareForPolicy(String polId) {
        int total = 0;
        for (Document d : collection.find(Filters.eq("policy_id", polId))) {
            Integer s = d.getInteger("percentage_share");
            if (s != null) total += s;
        }
        return total;
    }

    /**
     * Returns the sum of percentage_share for nominees of a policy,
     * excluding the nominee with the given nomineeId (used during update).
     */
    private int getTotalShareForPolicyExcluding(String polId, String excludeNomineeId) {
        int total = 0;
        for (Document d : collection.find(
                Filters.and(
                        Filters.eq("policy_id", polId),
                        Filters.ne("nominee_id", excludeNomineeId)
                ))) {
            Integer s = d.getInteger("percentage_share");
            if (s != null) total += s;
        }
        return total;
    }

    boolean validateInputs() {
        String pctErr = Validator.validatePositiveInteger(percentage.getText(), "Percentage Share");
        // Additional range check (1–100)
        if (pctErr == null) {
            int v = Integer.parseInt(percentage.getText().trim());
            if (v > 100) pctErr = "Percentage Share cannot exceed 100.";
        }
        return !Validator.hasErrors(this,
                Validator.validateId(nomineeId.getText(), "Nominee"),
                Validator.validateId(policyId.getText(), "Policy"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                pctErr
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        nomineeId .setText(String.valueOf(model.getValueAt(row, 0)));
        policyId  .setText(String.valueOf(model.getValueAt(row, 1)));
        name      .setText(String.valueOf(model.getValueAt(row, 2)));
        String rel = String.valueOf(model.getValueAt(row, 3));
        for (int i = 0; i < relationshipBox.getItemCount(); i++) {
            if (relationshipBox.getItemAt(i).equals(rel)) { relationshipBox.setSelectedIndex(i); break; }
        }
        percentage.setText(String.valueOf(model.getValueAt(row, 4)));
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{nomineeId, policyId, name, percentage}) f.setText("");
        relationshipBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 115, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
