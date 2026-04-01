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
 * DocumentStoreForm — CRUD interface for the DocumentStore collection.
 *
 * Why standalone (separate from embedded documents[] in Claims)?
 *   Documents in Claims[] are embedded for fast claim-level retrieval (read-side).
 *   This standalone collection serves different, cross-cutting purposes:
 *     • KYC documents tied to Policyholders (not claims) — Aadhaar, PAN, etc.
 *     • Policy documents tied to Policies — policy bond PDFs, endorsements
 *     • Verification team queries: "all unverified documents across ALL claims today"
 *     • Document expiry tracking and compliance reporting
 *   Attempting to embed KYC docs in Policyholders and policy docs in Policies
 *   AND claim docs in Claims would scatter document management across 3 collections.
 *   A single DocumentStore provides a unified document registry.
 *
 * Applied Constraints:
 *  CD1 : document_id must be unique (unique index)
 *  CD2 : document_type ∈ {Aadhaar, PAN, Hospital Bill, Prescription,
 *                          Police Report, Policy Bond, Endorsement, Other}
 *  CD3 : entity_type ∈ {Policyholder, Policy, Claim} — what this doc belongs to
 *  CD4 : entity_id must not be empty (FK to the parent entity)
 *  CD5 : verification_status ∈ {Pending, Verified, Rejected}
 *
 * NoSQL Pattern:
 *  - Polymorphic reference pattern: entity_type + entity_id together form a
 *    flexible FK that can point to Policyholders, Policies, or Claims.
 *  - Indexed on (entity_type, entity_id) for fast parent-level doc lookups.
 */
public class DocumentStoreForm extends JFrame {

    private static final String[] DOC_TYPES = {
        "Aadhaar", "PAN", "Hospital Bill", "Prescription",
        "Police Report", "Policy Bond", "Endorsement", "Other"
    };
    private static final String[] ENTITY_TYPES      = {"Policyholder", "Policy", "Claim"};
    private static final String[] VERIFY_STATUSES   = {"Pending", "Verified", "Rejected"};

    private JTextField id, entityId, fileUrl, remarks;
    private JComboBox<String> docTypeBox, entityTypeBox, verifyBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public DocumentStoreForm() {
        setTitle("Document Store");
        setSize(760, 510);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("DocumentStore");

        // Unique index on document_id (CD1)
        collection.createIndex(new Document("document_id", 1), new IndexOptions().unique(true));
        // Compound index: "find all docs for a specific claim/policy/holder"
        collection.createIndex(new Document("entity_type", 1).append("entity_id", 1));
        // Index on verification_status: "find all pending docs"
        collection.createIndex(new Document("verification_status", 1));

        // --- Labels & Fields ---
        addLabel("Document ID:",   20,  20); id         = addField(145,  20, 120);
        addLabel("Doc Type:",      20,  55);
        docTypeBox = new JComboBox<>(DOC_TYPES);
        docTypeBox.setBounds(145, 55, 160, 25); add(docTypeBox);
        addLabel("Entity Type:",   20,  90);
        entityTypeBox = new JComboBox<>(ENTITY_TYPES);
        entityTypeBox.setBounds(145, 90, 130, 25); add(entityTypeBox);
        addLabel("Entity ID:",     20, 125); entityId   = addField(145, 125, 140);
        JLabel hint = new JLabel("(PH/P/CL ID)"); hint.setBounds(295, 125, 100, 25); add(hint);
        addLabel("File URL:",      20, 160); fileUrl    = addField(145, 160, 250);
        addLabel("Remarks:",       20, 195); remarks    = addField(145, 195, 250);
        addLabel("Verify Status:", 20, 230);
        verifyBox = new JComboBox<>(VERIFY_STATUSES);
        verifyBox.setBounds(145, 230, 130, 25); add(verifyBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  268, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 268, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 268, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 268, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 268, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Doc ID", "Type", "Entity Type", "Entity ID", "Verify Status", "Upload Date"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 305, 710, 175);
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

        Document doc = new Document("document_id",         id.getText().trim())
                .append("document_type",        (String) docTypeBox.getSelectedItem())
                .append("entity_type",          (String) entityTypeBox.getSelectedItem())
                .append("entity_id",            entityId.getText().trim())
                .append("file_url",             fileUrl.getText().trim())
                .append("remarks",              remarks.getText().trim())
                .append("verification_status",  (String) verifyBox.getSelectedItem())
                .append("upload_date",          new SimpleDateFormat("yyyy-MM-dd").format(new Date()));

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Document stored successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Document ID.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("document_id"),
                    d.getString("document_type"),
                    d.getString("entity_type"),
                    d.getString("entity_id"),
                    d.getString("verification_status"),
                    d.getString("upload_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(id.getText(), "Document");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        collection.updateOne(
                Filters.eq("document_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("verification_status", (String) verifyBox.getSelectedItem()),
                        Updates.set("remarks",             remarks.getText().trim())
                )
        );
        JOptionPane.showMessageDialog(this, "Document updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Document");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete document '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("document_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Document deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Document"),
                Validator.validateNotEmpty(entityId.getText(), "Entity ID"),
                Validator.validateNotEmpty(fileUrl.getText(), "File URL")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id.setText(String.valueOf(model.getValueAt(row, 0)));
        String dt = String.valueOf(model.getValueAt(row, 1));
        for (int i = 0; i < docTypeBox.getItemCount(); i++) {
            if (docTypeBox.getItemAt(i).equals(dt)) { docTypeBox.setSelectedIndex(i); break; }
        }
        String et = String.valueOf(model.getValueAt(row, 2));
        for (int i = 0; i < entityTypeBox.getItemCount(); i++) {
            if (entityTypeBox.getItemAt(i).equals(et)) { entityTypeBox.setSelectedIndex(i); break; }
        }
        entityId.setText(String.valueOf(model.getValueAt(row, 3)));
        String vs = String.valueOf(model.getValueAt(row, 4));
        for (int i = 0; i < verifyBox.getItemCount(); i++) {
            if (verifyBox.getItemAt(i).equals(vs)) { verifyBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, entityId, fileUrl, remarks}) f.setText("");
        docTypeBox.setSelectedIndex(0);
        entityTypeBox.setSelectedIndex(0);
        verifyBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 130, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
