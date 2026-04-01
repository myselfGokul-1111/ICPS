package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.ArrayList;
import java.util.List;

/**
 * NomineeForm — CRUD interface for the Nominees collection.
 *
 * Why standalone (not only embedded in Policies)?
 *   The assignment schema embeds nominees[] inside each Policy document, which
 *   is correct for the read-side (fetching policy + nominees in one query).
 *   However, a standalone Nominees collection is also maintained because:
 *     • The same person (e.g. a spouse) may be a nominee on MULTIPLE policies.
 *       Embedding duplicates their personal details in each policy document.
 *     • Legal / compliance teams query nominees independently:
 *         "Find all policies where Meena is a nominee"
 *         "Find nominees with less than 100% share total for a policy"
 *     • Nominee details can change (name correction, address) without rewriting
 *       every policy document that embeds them.
 *   This is the referencing pattern for shared, reusable sub-entities.
 *
 * Applied Constraints:
 *  CN1 : nominee_id must be unique (unique index)
 *  CN2 : name cannot be empty
 *  CN3 : relationship ∈ {Spouse, Child, Parent, Sibling, Other}
 *  CN4 : percentage_share must be between 1 and 100
 *  CN5 : Total percentage_share across all nominees of one policy must equal 100
 *        (enforced at insert/update time)
 *  CN6 : Referenced policy_id must exist in Policies collection
 *
 * NoSQL Pattern:
 *  - Referenced document. Policies.nominees[] array can store nominee_ids for
 *    the fast embedded snapshot; this collection is the canonical source.
 *  - Compound index on {policy_id} for fast "all nominees of policy P" queries.
 */
public class NomineeForm extends JFrame {

    private static final String[] RELATIONSHIPS = {"Spouse", "Child", "Parent", "Sibling", "Other"};

    private JTextField id, policyId, name, percentage;
    private JComboBox<String> relationBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public NomineeForm() {
        setTitle("Nominees");
        setSize(700, 450);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("Nominees");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // Unique index on nominee_id (CN1)
        collection.createIndex(new Document("nominee_id", 1), new IndexOptions().unique(true));
        // Index on policy_id: "find all nominees for policy P"
        collection.createIndex(new Document("policy_id", 1));

        // --- Labels & Fields ---
        addLabel("Nominee ID:",   20,  20); id           = addField(140,  20, 110);
        addLabel("Policy ID:",    20,  55); policyId     = addField(140,  55, 120);
        addLabel("Name:",         20,  90); name         = addField(140,  90, 200);
        addLabel("Relationship:", 20, 125);
        relationBox = new JComboBox<>(RELATIONSHIPS);
        relationBox.setBounds(140, 125, 130, 25); add(relationBox);
        addLabel("Share % :",     20, 160); percentage   = addField(140, 160,  70);
        JLabel hint = new JLabel("(1–100)"); hint.setBounds(220, 160, 70, 25); add(hint);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  200, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 200, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 200, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 200, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 200, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Nominee ID", "Policy ID", "Name", "Relationship", "Share %"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 238, 650, 180);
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

        // CN6: policy must exist
        if (policyCollection.find(Filters.eq("policy_id", polId)).first() == null) {
            JOptionPane.showMessageDialog(this,
                    "Policy ID '" + polId + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        int newPct = Integer.parseInt(percentage.getText().trim());

        // CN5: total share for this policy must not exceed 100
        int existingTotal = getTotalShareForPolicy(polId, null);
        if (existingTotal + newPct > 100) {
            JOptionPane.showMessageDialog(this,
                    "Total share for policy '" + polId + "' would exceed 100%.\n"
                            + "Current total: " + existingTotal + "%, adding: " + newPct + "%.",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Document doc = new Document("nominee_id",        id.getText().trim())
                .append("policy_id",         polId)
                .append("name",              name.getText().trim())
                .append("relationship",      (String) relationBox.getSelectedItem())
                .append("percentage_share",  newPct);

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Nominee inserted successfully.");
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

        String nomId  = id.getText().trim();
        String polId  = policyId.getText().trim();
        int    newPct = Integer.parseInt(percentage.getText().trim());

        // CN5: recalculate total excluding this nominee, then add new value
        int existingTotal = getTotalShareForPolicy(polId, nomId);
        if (existingTotal + newPct > 100) {
            JOptionPane.showMessageDialog(this,
                    "Updated total share would exceed 100%.\n"
                            + "Other nominees total: " + existingTotal + "%, updating to: " + newPct + "%.",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        collection.updateOne(
                Filters.eq("nominee_id", nomId),
                Updates.combine(
                        Updates.set("name",             name.getText().trim()),
                        Updates.set("relationship",     (String) relationBox.getSelectedItem()),
                        Updates.set("percentage_share", newPct)
                )
        );
        JOptionPane.showMessageDialog(this, "Nominee updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Nominee");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete nominee '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("nominee_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Nominee deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Sums percentage_share for all nominees of a given policy,
     * optionally excluding one nominee by ID (used during update).
     */
    int getTotalShareForPolicy(String polId, String excludeNomineeId) {
        int total = 0;
        for (Document d : collection.find(Filters.eq("policy_id", polId))) {
            if (excludeNomineeId != null && excludeNomineeId.equals(d.getString("nominee_id")))
                continue;
            Integer pct = d.getInteger("percentage_share");
            if (pct != null) total += pct;
        }
        return total;
    }

    boolean validateInputs() {
        String pctErr = null;
        String pctStr = percentage.getText().trim();
        if (pctStr.isEmpty()) {
            pctErr = "Share % is required.";
        } else {
            try {
                int p = Integer.parseInt(pctStr);
                if (p < 1 || p > 100) pctErr = "Share % must be between 1 and 100.";
            } catch (NumberFormatException e) {
                pctErr = "Share % must be a valid integer.";
            }
        }
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Nominee"),
                Validator.validateId(policyId.getText(), "Policy"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                pctErr
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id        .setText(String.valueOf(model.getValueAt(row, 0)));
        policyId  .setText(String.valueOf(model.getValueAt(row, 1)));
        name      .setText(String.valueOf(model.getValueAt(row, 2)));
        String rel = String.valueOf(model.getValueAt(row, 3));
        for (int i = 0; i < relationBox.getItemCount(); i++) {
            if (relationBox.getItemAt(i).equals(rel)) { relationBox.setSelectedIndex(i); break; }
        }
        percentage.setText(String.valueOf(model.getValueAt(row, 4)));
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, policyId, name, percentage}) f.setText("");
        relationBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
