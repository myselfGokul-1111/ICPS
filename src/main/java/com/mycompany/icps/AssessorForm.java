package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;

/**
 * AssessorForm — manages the ClaimAssessors collection.
 *
 * Constraints enforced:
 *  - assessor_id must be unique
 *  - Name cannot be empty
 *  - Phone must be 10 digits and unique
 *  RBAC: only ADMIN can add/edit/delete assessors.
 *  Session timeout checked on every action.
 */
public class AssessorForm extends JFrame {

    private JTextField  idField, nameField, phoneField;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public AssessorForm() {
        setTitle("Claim Assessors");
        setSize(620, 420);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("ClaimAssessors");

        // ── Labels ──────────────────────────────────────────────────────
        add(new JLabel("Assessor ID")).setBounds(20,  5, 90, 15);
        add(new JLabel("Name")).setBounds(130, 5, 90, 15);
        add(new JLabel("Phone")).setBounds(240, 5, 90, 15);

        // ── Fields ──────────────────────────────────────────────────────
        idField    = new JTextField(); idField.setBounds(20,  22, 100, 25); add(idField);
        nameField  = new JTextField(); nameField.setBounds(130, 22, 100, 25); add(nameField);
        phoneField = new JTextField(); phoneField.setBounds(240, 22, 150, 25); add(phoneField);

        // ── Buttons ─────────────────────────────────────────────────────
        JButton insert = new JButton("Insert"); insert.setBounds(20,  60, 80, 25); add(insert);
        JButton view   = new JButton("View");   view.setBounds(110,  60, 80, 25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200, 60, 90, 25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300, 60, 90, 25); add(delete);

        // RBAC: only ADMIN manages assessors.
        boolean isAdmin = SessionManager.isAdmin();
        insert.setEnabled(isAdmin);
        update.setEnabled(isAdmin);
        delete.setEnabled(isAdmin);

        // ── Table ────────────────────────────────────────────────────────
        model = new DefaultTableModel(new String[]{"ID", "Name", "Phone"}, 0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 100, 560, 250);
        add(sp);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    // ── Validation ────────────────────────────────────────────────────────

    private boolean validateInsert() {
        String aid   = idField.getText().trim();
        String aname = nameField.getText().trim();
        String phone = phoneField.getText().trim();

        if (ValidationUtil.isBlank(aid) || ValidationUtil.isBlank(aname)) {
            ValidationUtil.error(this, "Assessor ID and Name are required."); return false;
        }
        if (!ValidationUtil.isValidPhone(phone)) {
            ValidationUtil.error(this, "Phone must be exactly 10 digits."); return false;
        }
        // assessor_id unique.
        if (collection.find(new Document("assessor_id", aid)).first() != null) {
            ValidationUtil.error(this, "Assessor ID '" + aid + "' already exists."); return false;
        }
        // Phone unique among assessors.
        if (collection.find(new Document("phone", phone)).first() != null) {
            ValidationUtil.error(this, "Phone '" + phone + "' is already registered to another assessor."); return false;
        }
        return true;
    }

    // ── CRUD ──────────────────────────────────────────────────────────────

    void insertData() {
        if (checkTimeout()) return;
        if (!validateInsert()) return;
        collection.insertOne(new Document("assessor_id", idField.getText().trim())
                .append("name",  nameField.getText().trim())
                .append("phone", phoneField.getText().trim()));
        ValidationUtil.info(this, "Assessor inserted.");
        loadData();
    }

    void loadData() {
        if (checkTimeout()) return;
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("assessor_id"),
                    d.getString("name"),
                    d.getString("phone")
            });
        }
    }

    void updateData() {
        if (checkTimeout()) return;
        String aid = idField.getText().trim();
        if (ValidationUtil.isBlank(aid)) {
            ValidationUtil.error(this, "Enter Assessor ID to update."); return;
        }
        if (collection.find(new Document("assessor_id", aid)).first() == null) {
            ValidationUtil.warn(this, "No assessor found with ID '" + aid + "'."); return;
        }
        String phone = phoneField.getText().trim();
        if (!phone.isEmpty() && !ValidationUtil.isValidPhone(phone)) {
            ValidationUtil.error(this, "Phone must be exactly 10 digits."); return;
        }
        collection.updateOne(new Document("assessor_id", aid),
                new Document("$set", new Document("phone", phone)));
        ValidationUtil.info(this, "Assessor updated.");
        loadData();
    }

    void deleteData() {
        if (checkTimeout()) return;
        String aid = idField.getText().trim();
        if (ValidationUtil.isBlank(aid)) {
            ValidationUtil.error(this, "Enter Assessor ID to delete."); return;
        }
        if (collection.find(new Document("assessor_id", aid)).first() == null) {
            ValidationUtil.warn(this, "No assessor found with ID '" + aid + "'."); return;
        }
        if (!ValidationUtil.confirm(this, "Delete assessor '" + aid + "'?")) return;
        collection.deleteOne(new Document("assessor_id", aid));
        ValidationUtil.info(this, "Assessor deleted.");
        loadData();
    }

    private boolean checkTimeout() {
        if (SessionManager.checkTimeout()) {
            ValidationUtil.warn(this, "Session timed out. Please log in again.");
            dispose(); SessionManager.logout(); new LoginForm(); return true;
        }
        return false;
    }
}
