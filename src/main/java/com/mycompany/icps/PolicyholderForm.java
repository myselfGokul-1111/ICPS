package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;

/**
 * PolicyholderForm — manages the Policyholders collection.
 *
 * Constraints enforced:
 *  #1  Phone = 10 digits
 *  #2  Email must be unique (MongoDB unique index + pre-check)
 *  #3  policyholder_id must be unique
 *  #4  Name cannot be empty
 *  #5  Age must be > 18
 *  #6  Gender ∈ {Male, Female, Other}
 *  #18 Email format validation
 *  #20 Phone unique across users
 *  RBAC: POLICYHOLDER sees only their own record; ADMIN/AGENT see all.
 *  Session timeout checked on every action.
 *
 * FIX (original bug): view button had insert.setBounds(...) → corrected to
 * view.setBounds(...) so the View button is placed properly.
 */
public class PolicyholderForm extends JFrame {

    private JTextField  idField, nameField, phoneField, emailField, ageField;
    private JComboBox<String> genderBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public PolicyholderForm() {
        setTitle("Policyholders");
        setSize(700, 450);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        // RBAC: POLICYHOLDER may not open this form to browse all records.
        if (SessionManager.isPolicyholder()) {
            // Show only their own data — we reuse this form but restrict later.
        }

        collection = MongoDBConnection.getDatabase().getCollection("Policyholders");

        // ── Labels ──────────────────────────────────────────────────────────
        int lx = 20, ly = 5, lh = 15, gap = 110;
        String[] labels = {"PH ID", "Name", "Phone", "Email", "Age", "Gender"};
        for (int i = 0; i < labels.length; i++) {
            JLabel l = new JLabel(labels[i]);
            l.setBounds(lx + i * gap, ly, 100, lh);
            add(l);
        }

        // ── Fields ──────────────────────────────────────────────────────────
        idField    = new JTextField(); idField.setBounds(20,  22, 100, 25); add(idField);
        nameField  = new JTextField(); nameField.setBounds(130, 22, 100, 25); add(nameField);
        phoneField = new JTextField(); phoneField.setBounds(240, 22, 100, 25); add(phoneField);
        emailField = new JTextField(); emailField.setBounds(350, 22, 130, 25); add(emailField);
        ageField   = new JTextField(); ageField.setBounds(490,  22, 50,  25); add(ageField);

        genderBox  = new JComboBox<>(new String[]{"Male", "Female", "Other"});
        genderBox.setBounds(550, 22, 90, 25); add(genderBox);

        // ── Buttons ─────────────────────────────────────────────────────────
        JButton insert = new JButton("Insert"); insert.setBounds(20,  60, 80, 25); add(insert);
        JButton view   = new JButton("View");   view.setBounds(110,  60, 80, 25); add(view);   // FIX: was insert.setBounds(...)
        JButton update = new JButton("Update"); update.setBounds(200, 60, 90, 25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300, 60, 90, 25); add(delete);

        // Disable insert/update/delete for POLICYHOLDER role.
        boolean readOnly = SessionManager.isPolicyholder();
        insert.setEnabled(!readOnly);
        update.setEnabled(!readOnly);
        delete.setEnabled(!readOnly);

        // ── Table ────────────────────────────────────────────────────────────
        model = new DefaultTableModel(
                new String[]{"ID", "Name", "Phone", "Email", "Age", "Gender"}, 0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 100, 640, 280);
        add(sp);

        // ── Wire listeners ────────────────────────────────────────────────────
        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    // ── Validation ────────────────────────────────────────────────────────────

    private boolean validateInsert() {
        String pid   = idField.getText().trim();
        String pname = nameField.getText().trim();
        String ph    = phoneField.getText().trim();
        String em    = emailField.getText().trim();
        String ageStr = ageField.getText().trim();
        String gender = (String) genderBox.getSelectedItem();

        // Constraint #4: Name not empty.
        if (ValidationUtil.isBlank(pid) || ValidationUtil.isBlank(pname)) {
            ValidationUtil.error(this, "ID and Name are required."); return false;
        }
        // Constraint #1: Phone 10 digits.
        if (!ValidationUtil.isValidPhone(ph)) {
            ValidationUtil.error(this, "Phone must be exactly 10 digits."); return false;
        }
        // Constraint #18: Email format.
        if (!ValidationUtil.isValidEmail(em)) {
            ValidationUtil.error(this, "Enter a valid email (e.g. user@example.com)."); return false;
        }
        // Constraint #5: Age > 18.
        int age = ValidationUtil.parseIntSafe(ageStr);
        if (age == -1) {
            ValidationUtil.error(this, "Age must be a number."); return false;
        }
        if (!ValidationUtil.isAdult(age)) {
            ValidationUtil.error(this, "Age must be greater than 18."); return false;
        }
        // Constraint #6: Gender.
        if (!ValidationUtil.isValidGender(gender)) {
            ValidationUtil.error(this, "Gender must be Male, Female, or Other."); return false;
        }
        // Constraint #3: policyholder_id unique.
        if (collection.find(new Document("policyholder_id", pid)).first() != null) {
            ValidationUtil.error(this, "Policyholder ID '" + pid + "' already exists."); return false;
        }
        // Constraint #2: Email unique.
        if (collection.find(new Document("email", em)).first() != null) {
            ValidationUtil.error(this, "Email '" + em + "' is already registered."); return false;
        }
        // Constraint #20: Phone unique across policyholders.
        if (collection.find(new Document("phone", ph)).first() != null) {
            ValidationUtil.error(this, "Phone '" + ph + "' is already registered."); return false;
        }
        return true;
    }

    // ── CRUD ─────────────────────────────────────────────────────────────────

    void insertData() {
        if (checkTimeout()) return;
        if (!validateInsert()) return;

        Document doc = new Document("policyholder_id", idField.getText().trim())
                .append("name",   nameField.getText().trim())
                .append("phone",  phoneField.getText().trim())
                .append("email",  emailField.getText().trim())
                .append("age",    ValidationUtil.parseIntSafe(ageField.getText()))
                .append("gender", genderBox.getSelectedItem());

        collection.insertOne(doc);
        ValidationUtil.info(this, "Policyholder inserted successfully.");
        loadData();
    }

    void loadData() {
        if (checkTimeout()) return;
        model.setRowCount(0);

        // RBAC #4: POLICYHOLDER sees only their own record.
        Document filter = new Document();
        if (SessionManager.isPolicyholder()) {
            filter.append("policyholder_id", SessionManager.getPolicyholderId());
        }

        for (Document d : collection.find(filter)) {
            model.addRow(new Object[]{
                    d.getString("policyholder_id"),
                    d.getString("name"),
                    d.getString("phone"),
                    d.getString("email"),
                    d.getInteger("age"),
                    d.getString("gender")
            });
        }
    }

    void updateData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter the Policyholder ID to update."); return;
        }
        // Validate phone if provided.
        String ph = phoneField.getText().trim();
        if (!ph.isEmpty() && !ValidationUtil.isValidPhone(ph)) {
            ValidationUtil.error(this, "Phone must be exactly 10 digits."); return;
        }
        if (collection.find(new Document("policyholder_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No record found with ID '" + pid + "'."); return;
        }
        Document set = new Document();
        if (!ph.isEmpty())                        set.append("phone", ph);
        if (!emailField.getText().trim().isEmpty()) {
            String em = emailField.getText().trim();
            if (!ValidationUtil.isValidEmail(em)) {
                ValidationUtil.error(this, "Enter a valid email."); return;
            }
            set.append("email", em);
        }
        if (set.isEmpty()) {
            ValidationUtil.warn(this, "No fields to update."); return;
        }
        collection.updateOne(new Document("policyholder_id", pid), new Document("$set", set));
        ValidationUtil.info(this, "Updated successfully.");
        loadData();
    }

    void deleteData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter the Policyholder ID to delete."); return;
        }
        if (collection.find(new Document("policyholder_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No record found with ID '" + pid + "'."); return;
        }
        if (!ValidationUtil.confirm(this, "Delete policyholder '" + pid + "'?")) return;
        collection.deleteOne(new Document("policyholder_id", pid));
        ValidationUtil.info(this, "Deleted successfully.");
        loadData();
    }

    // ── Session helper ────────────────────────────────────────────────────────

    /** Constraint #3 (security): auto-logout on inactivity. */
    private boolean checkTimeout() {
        if (SessionManager.checkTimeout()) {
            ValidationUtil.warn(this, "Session timed out. Please log in again.");
            dispose();
            SessionManager.logout();
            new LoginForm();
            return true;
        }
        return false;
    }
}
