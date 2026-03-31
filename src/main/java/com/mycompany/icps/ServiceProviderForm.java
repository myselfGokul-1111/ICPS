package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;

/**
 * ServiceProviderForm — manages the ServiceProviders collection.
 *
 * Constraints enforced:
 *  #19 provider_id unique
 *  #20 approval_status ∈ {Approved, Pending, Rejected}
 *  #1  Phone = 10 digits
 *  #4  Name cannot be empty
 *  RBAC: only ADMIN can approve/reject; AGENT can view.
 *  Session timeout checked on every action.
 */
public class ServiceProviderForm extends JFrame {

    private JTextField  idField, nameField, typeField, phoneField;
    private JComboBox<String> approvalBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public ServiceProviderForm() {
        setTitle("Service Providers");
        setSize(700, 430);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("ServiceProviders");

        // ── Labels ──────────────────────────────────────────────────────
        String[] labels = {"Provider ID", "Name", "Type", "Phone", "Approval Status"};
        int[]    labelX = {20, 130, 250, 360, 470};
        for (int i = 0; i < labels.length; i++) {
            JLabel l = new JLabel(labels[i]); l.setBounds(labelX[i], 5, 110, 15); add(l);
        }

        // ── Fields ──────────────────────────────────────────────────────
        idField      = new JTextField(); idField.setBounds(20,  22, 100, 25); add(idField);
        nameField    = new JTextField(); nameField.setBounds(130, 22, 100, 25); add(nameField);
        typeField    = new JTextField(); typeField.setBounds(250,  22, 100, 25); add(typeField);
        phoneField   = new JTextField(); phoneField.setBounds(360, 22, 100, 25); add(phoneField);

        // Constraint #20: approval_status dropdown.
        approvalBox  = new JComboBox<>(new String[]{"Pending", "Approved", "Rejected"});
        approvalBox.setBounds(470, 22, 120, 25); add(approvalBox);

        // ── Buttons ─────────────────────────────────────────────────────
        JButton insert = new JButton("Insert"); insert.setBounds(20,  60, 80, 25); add(insert);
        JButton view   = new JButton("View");   view.setBounds(110,  60, 80, 25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200, 60, 90, 25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300, 60, 90, 25); add(delete);

        // RBAC: only ADMIN can insert/update/delete service providers.
        boolean isAdmin = SessionManager.isAdmin();
        insert.setEnabled(isAdmin);
        update.setEnabled(isAdmin);
        delete.setEnabled(isAdmin);

        // ── Table ────────────────────────────────────────────────────────
        model = new DefaultTableModel(
                new String[]{"ID", "Name", "Type", "Phone", "Approval"}, 0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 100, 640, 260);
        add(sp);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    // ── Validation ────────────────────────────────────────────────────────

    private boolean validateInsert() {
        String pid    = idField.getText().trim();
        String pname  = nameField.getText().trim();
        String type   = typeField.getText().trim();
        String phone  = phoneField.getText().trim();

        // Constraint #4: Name not empty.
        if (ValidationUtil.isBlank(pid) || ValidationUtil.isBlank(pname) || ValidationUtil.isBlank(type)) {
            ValidationUtil.error(this, "Provider ID, Name, and Type are all required."); return false;
        }
        // Constraint #1: Phone 10 digits.
        if (!ValidationUtil.isValidPhone(phone)) {
            ValidationUtil.error(this, "Phone must be exactly 10 digits."); return false;
        }
        // Constraint #19: provider_id unique.
        if (collection.find(new Document("provider_id", pid)).first() != null) {
            ValidationUtil.error(this, "Provider ID '" + pid + "' already exists."); return false;
        }
        return true;
    }

    // ── CRUD ──────────────────────────────────────────────────────────────

    void insertData() {
        if (checkTimeout()) return;
        if (!validateInsert()) return;

        String approvalStatus = (String) approvalBox.getSelectedItem(); // Constraint #20

        collection.insertOne(new Document("provider_id",     idField.getText().trim())
                .append("name",            nameField.getText().trim())
                .append("provider_type",   typeField.getText().trim())
                .append("phone",           phoneField.getText().trim())
                .append("approval_status", approvalStatus));

        ValidationUtil.info(this, "Service Provider inserted successfully.");
        loadData();
    }

    void loadData() {
        if (checkTimeout()) return;
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("provider_id"),
                    d.getString("name"),
                    d.getString("provider_type"),
                    d.getString("phone"),
                    d.getString("approval_status")
            });
        }
    }

    void updateData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter Provider ID to update."); return;
        }
        if (collection.find(new Document("provider_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No provider found with ID '" + pid + "'."); return;
        }
        Document set = new Document();
        String phone = phoneField.getText().trim();
        if (!phone.isEmpty()) {
            if (!ValidationUtil.isValidPhone(phone)) {
                ValidationUtil.error(this, "Phone must be exactly 10 digits."); return;
            }
            set.append("phone", phone);
        }
        // Constraint #20: validate approval_status.
        String approval = (String) approvalBox.getSelectedItem();
        set.append("approval_status", approval);

        if (set.isEmpty()) {
            ValidationUtil.warn(this, "No fields to update."); return;
        }
        collection.updateOne(new Document("provider_id", pid), new Document("$set", set));
        ValidationUtil.info(this, "Provider updated.");
        loadData();
    }

    void deleteData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter Provider ID to delete."); return;
        }
        if (collection.find(new Document("provider_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No provider found with ID '" + pid + "'."); return;
        }
        if (!ValidationUtil.confirm(this, "Delete provider '" + pid + "'?")) return;
        collection.deleteOne(new Document("provider_id", pid));
        ValidationUtil.info(this, "Provider deleted.");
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
