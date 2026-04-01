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
 * The DocumentStore centralises metadata for all claim-supporting documents
 * (bills, medical reports, prescriptions, FIRs, etc.).
 *
 * Applied Constraints:
 *  C-DS1 : document_id must be unique (unique index)
 *  C-DS2 : claim_id must reference an existing claim (referential integrity)
 *  C-DS3 : document_type ∈ {Medical Bill, Discharge Summary, Prescription,
 *           Lab Report, FIR, Death Certificate, Repair Invoice, Other}
 *  C-DS4 : file_name cannot be empty
 *  C-DS5 : file_size_kb must be a positive integer (max 10240 KB = 10 MB)
 *  C-DS6 : upload_date is auto-stamped on insert (not user-editable)
 *  C-DS7 : verified_status ∈ {Pending, Verified, Rejected}
 *
 * NoSQL Patterns:
 *  - Standalone DocumentStore collection for independent document management
 *    (upload, verify, reject) without loading entire claim records.
 *  - On insert, document metadata is pushed into Claims.documents[] array
 *    (dual-write) for single-query claim retrieval.
 *  - Compound index on {claim_id, document_type} for
 *    "find all bills for claim X" queries.
 *  - Compound index on {claim_id, verified_status} for
 *    "find unverified documents for claim X" queries.
 */
public class DocumentStoreForm extends JFrame {

    private static final String[] DOC_TYPES = {
        "Medical Bill", "Discharge Summary", "Prescription",
        "Lab Report", "FIR", "Death Certificate", "Repair Invoice", "Other"
    };
    private static final String[] VERIFY_STATUSES = {"Pending", "Verified", "Rejected"};

    private JTextField documentId, claimId, fileName, fileSizeKb, remarks;
    private JComboBox<String> docTypeBox, verifyBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> claimCollection;

    public DocumentStoreForm() {
        setTitle("Document Store");
        setSize(760, 530);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection      = MongoDBConnection.getDatabase().getCollection("DocumentStore");
        claimCollection = MongoDBConnection.getDatabase().getCollection("Claims");

        // C-DS1: unique index on document_id
        collection.createIndex(new Document("document_id", 1), new IndexOptions().unique(true));
        // Compound indexes for query patterns
        collection.createIndex(new Document("claim_id", 1).append("document_type",    1));
        collection.createIndex(new Document("claim_id", 1).append("verified_status", 1));

        // --- Labels & Fields ---
        addLabel("Document ID:",   20,  20); documentId = addField(140,  20, 130);
        addLabel("Claim ID:",      20,  55); claimId    = addField(140,  55, 130);
        addLabel("File Name:",     20,  90); fileName   = addField(140,  90, 220);
        addLabel("Size (KB):",     20, 125); fileSizeKb = addField(140, 125,  90);
        JLabel sizeHint = new JLabel("(max 10240 KB)");
        sizeHint.setBounds(238, 125, 120, 25); add(sizeHint);
        addLabel("Remarks:",       20, 160); remarks    = addField(140, 160, 280);
        addLabel("Doc Type:",     420,  20);
        docTypeBox = new JComboBox<>(DOC_TYPES);
        docTypeBox.setBounds(510, 20, 200, 25); add(docTypeBox);
        addLabel("Verify Status:", 420, 55);
        verifyBox = new JComboBox<>(VERIFY_STATUSES);
        verifyBox.setBounds(530, 55, 130, 25); add(verifyBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  205, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 205, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 205, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 205, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 205, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Doc ID", "Claim ID", "Type", "File Name", "Size (KB)", "Status", "Uploaded On"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 245, 710, 250);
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

        String cid      = claimId.getText().trim();
        int    sizeKb   = Integer.parseInt(fileSizeKb.getText().trim());

        // C-DS2: claim must exist
        if (claimCollection.find(Filters.eq("claim_id", cid)).first() == null) {
            JOptionPane.showMessageDialog(this,
                    "Claim ID '" + cid + "' does not exist.",
                    "Referential Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // C-DS5: file size ≤ 10240 KB
        if (sizeKb > 10240) {
            JOptionPane.showMessageDialog(this,
                    "File size " + sizeKb + " KB exceeds the 10 MB (10240 KB) limit.",
                    "Constraint Violation", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String uploadDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
        String docType    = (String) docTypeBox.getSelectedItem();
        String verStatus  = (String) verifyBox.getSelectedItem();

        Document doc = new Document("document_id",      documentId.getText().trim())
                .append("claim_id",       cid)
                .append("document_type",  docType)
                .append("file_name",      fileName.getText().trim())
                .append("file_size_kb",   sizeKb)
                .append("remarks",        remarks.getText().trim())
                .append("verified_status", verStatus)
                .append("upload_date",    uploadDate);

        try {
            collection.insertOne(doc);

            // Dual-write: push document metadata into Claims.documents[] array
            Document embedded = new Document("document_id",    documentId.getText().trim())
                    .append("document_type",  docType)
                    .append("file_name",      fileName.getText().trim())
                    .append("verified_status", verStatus)
                    .append("uploaded_on",    uploadDate);
            claimCollection.updateOne(
                    Filters.eq("claim_id", cid),
                    Updates.push("documents", embedded)
            );

            JOptionPane.showMessageDialog(this, "Document uploaded successfully.");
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
                    d.getString("claim_id"),
                    d.getString("document_type"),
                    d.getString("file_name"),
                    d.getInteger("file_size_kb"),
                    d.getString("verified_status"),
                    d.getString("upload_date")
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(documentId.getText(), "Document");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        Document existing = collection.find(
                Filters.eq("document_id", documentId.getText().trim())).first();
        if (existing == null) {
            JOptionPane.showMessageDialog(this, "Document ID not found.",
                    "Not Found", JOptionPane.ERROR_MESSAGE); return;
        }

        String newVerStatus = (String) verifyBox.getSelectedItem();

        // Update remarks and verification status only
        collection.updateOne(
                Filters.eq("document_id", documentId.getText().trim()),
                Updates.combine(
                        Updates.set("verified_status", newVerStatus),
                        Updates.set("remarks",         remarks.getText().trim())
                )
        );

        // Sync verified_status in the embedded Claims.documents array element
        claimCollection.updateOne(
                Filters.and(
                        Filters.eq("claim_id", existing.getString("claim_id")),
                        Filters.eq("documents.document_id", documentId.getText().trim())
                ),
                Updates.set("documents.$.verified_status", newVerStatus)
        );

        JOptionPane.showMessageDialog(this, "Document record updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(documentId.getText(), "Document");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete document '" + documentId.getText().trim() + "'?\n"
                + "This will also remove the entry from the linked claim's documents array.",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        // Remove from Claims.documents[] first
        Document existing = collection.find(
                Filters.eq("document_id", documentId.getText().trim())).first();
        if (existing != null) {
            claimCollection.updateOne(
                    Filters.eq("claim_id", existing.getString("claim_id")),
                    Updates.pull("documents",
                            new Document("document_id", documentId.getText().trim()))
            );
        }

        collection.deleteOne(Filters.eq("document_id", documentId.getText().trim()));
        JOptionPane.showMessageDialog(this, "Document deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(documentId.getText(), "Document"),
                Validator.validateId(claimId.getText(), "Claim"),
                Validator.validateNotEmpty(fileName.getText(), "File Name"),
                Validator.validatePositiveInteger(fileSizeKb.getText(), "File Size")
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        documentId.setText(String.valueOf(model.getValueAt(row, 0)));
        claimId   .setText(String.valueOf(model.getValueAt(row, 1)));
        String dt = String.valueOf(model.getValueAt(row, 2));
        for (int i = 0; i < docTypeBox.getItemCount(); i++) {
            if (docTypeBox.getItemAt(i).equals(dt)) { docTypeBox.setSelectedIndex(i); break; }
        }
        fileName  .setText(String.valueOf(model.getValueAt(row, 3)));
        fileSizeKb.setText(String.valueOf(model.getValueAt(row, 4)));
        String vs = String.valueOf(model.getValueAt(row, 5));
        for (int i = 0; i < verifyBox.getItemCount(); i++) {
            if (verifyBox.getItemAt(i).equals(vs)) { verifyBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{documentId, claimId, fileName, fileSizeKb, remarks})
            f.setText("");
        docTypeBox.setSelectedIndex(0);
        verifyBox .setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
