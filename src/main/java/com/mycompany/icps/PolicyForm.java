package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;
import java.util.*;

/**
 * PolicyForm — manages the Policies collection.
 *
 * Constraints enforced:
 *  #7  policy_id unique
 *  #8  premium_amount > 0
 *  #9  sum_assured > premium_amount
 *  #10 policy_start_date < policy_end_date
 *  #11 policy_status ∈ {Active, Expired, Cancelled}
 *  #12 nominee percentages must total 100%
 *  #22 One active policy per type/category per policyholder (optional, toggled by constant)
 *  RBAC: AGENT and ADMIN can insert/update/delete; POLICYHOLDER read-only.
 *  Session timeout checked on every action.
 */
public class PolicyForm extends JFrame {

    // Set to true to enforce one active policy per type per policyholder.
    private static final boolean ENFORCE_ONE_ACTIVE_PER_TYPE = true;

    private JTextField  idField, holderIdField, typeField, premiumField,
                        sumAssuredField, startDateField, endDateField,
                        nomineesField;
    private JComboBox<String> statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyholders;

    public PolicyForm() {
        setTitle("Policies");
        setSize(820, 470);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection   = MongoDBConnection.getDatabase().getCollection("Policies");
        policyholders = MongoDBConnection.getDatabase().getCollection("Policyholders");

        // ── Row 1 Labels ──────────────────────────────────────────────────
        String[] row1Labels = {"Policy ID","Holder ID","Type","Premium","Sum Assured"};
        int[] row1X = {20, 130, 250, 360, 470};
        for (int i = 0; i < row1Labels.length; i++) {
            JLabel l = new JLabel(row1Labels[i]); l.setBounds(row1X[i], 5, 100, 15); add(l);
        }
        idField         = new JTextField(); idField.setBounds(20,  22, 100, 25); add(idField);
        holderIdField   = new JTextField(); holderIdField.setBounds(130, 22, 100, 25); add(holderIdField);
        typeField       = new JTextField(); typeField.setBounds(250,  22, 90,  25); add(typeField);
        premiumField    = new JTextField(); premiumField.setBounds(360, 22, 90,  25); add(premiumField);
        sumAssuredField = new JTextField(); sumAssuredField.setBounds(470,22, 100, 25); add(sumAssuredField);

        // ── Row 2 Labels ──────────────────────────────────────────────────
        String[] row2Labels = {"Start (yyyy-MM-dd)","End (yyyy-MM-dd)","Status","Nominees (name:pct,name:pct)"};
        int[] row2X = {20, 175, 330, 440};
        for (int i = 0; i < row2Labels.length; i++) {
            JLabel l = new JLabel(row2Labels[i]); l.setBounds(row2X[i], 52, 170, 15); add(l);
        }
        startDateField = new JTextField(); startDateField.setBounds(20,  70, 145, 25); add(startDateField);
        endDateField   = new JTextField(); endDateField.setBounds(175, 70, 145, 25); add(endDateField);
        statusBox      = new JComboBox<>(new String[]{"Active","Expired","Cancelled"});
        statusBox.setBounds(330, 70, 100, 25); add(statusBox);
        nomineesField  = new JTextField("John:60,Jane:40");
        nomineesField.setBounds(440, 70, 270, 25); add(nomineesField);

        // ── Buttons ───────────────────────────────────────────────────────
        JButton insert = new JButton("Insert"); insert.setBounds(20,  105, 80, 25); add(insert);
        JButton view   = new JButton("View");   view.setBounds(110,  105, 80, 25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200, 105, 90, 25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300, 105, 90, 25); add(delete);

        boolean agentOrAdmin = SessionManager.isAgent(); // ADMIN is also considered agent-level
        insert.setEnabled(agentOrAdmin);
        update.setEnabled(agentOrAdmin);
        delete.setEnabled(agentOrAdmin);

        // ── Table ─────────────────────────────────────────────────────────
        model = new DefaultTableModel(
                new String[]{"ID","Holder","Type","Premium","Sum Assured","Start","End","Status"}, 0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 140, 760, 250);
        add(sp);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    // ── Validation ────────────────────────────────────────────────────────

    private boolean validateInsert() {
        String pid     = idField.getText().trim();
        String holderId = holderIdField.getText().trim();
        String type    = typeField.getText().trim();
        String premStr = premiumField.getText().trim();
        String sumStr  = sumAssuredField.getText().trim();
        String startStr = startDateField.getText().trim();
        String endStr   = endDateField.getText().trim();
        String nominees = nomineesField.getText().trim();

        // Blank checks
        if (ValidationUtil.isBlank(pid) || ValidationUtil.isBlank(holderId) || ValidationUtil.isBlank(type)) {
            ValidationUtil.error(this, "Policy ID, Holder ID, and Type are required."); return false;
        }
        // Constraint #7: policy_id unique.
        if (collection.find(new Document("policy_id", pid)).first() != null) {
            ValidationUtil.error(this, "Policy ID '" + pid + "' already exists."); return false;
        }
        // Referenced holder must exist (data integrity #11).
        if (policyholders.find(new Document("policyholder_id", holderId)).first() == null) {
            ValidationUtil.error(this, "Policyholder ID '" + holderId + "' does not exist."); return false;
        }
        // Constraint #8: premium > 0.
        double premium = ValidationUtil.parseDoubleSafe(premStr);
        if (premium <= 0) {
            ValidationUtil.error(this, "Premium amount must be greater than 0."); return false;
        }
        // Constraint #9: sum_assured > premium.
        double sumAssured = ValidationUtil.parseDoubleSafe(sumStr);
        if (sumAssured <= premium) {
            ValidationUtil.error(this, "Sum Assured must be greater than Premium Amount."); return false;
        }
        // Constraint #10: start < end.
        java.util.Date start = ValidationUtil.parseDateSafe(startStr);
        java.util.Date end   = ValidationUtil.parseDateSafe(endStr);
        if (start == null || end == null) {
            ValidationUtil.error(this, "Dates must be in yyyy-MM-dd format."); return false;
        }
        if (!start.before(end)) {
            ValidationUtil.error(this, "Start date must be before end date."); return false;
        }
        // Constraint #12: nominee percentages total = 100%.
        if (!validateNominees(nominees)) return false;
        // Constraint #22: one active policy per type per policyholder.
        if (ENFORCE_ONE_ACTIVE_PER_TYPE) {
            Document dup = collection.find(new Document("policyholder_id", holderId)
                    .append("policy_type", type)
                    .append("policy_status", "Active")).first();
            if (dup != null) {
                ValidationUtil.error(this, "Policyholder already has an Active policy of type '" + type + "'."); return false;
            }
        }
        return true;
    }

    /** Constraint #12: parse "name:pct,name:pct" and verify total == 100. */
    private boolean validateNominees(String nominees) {
        if (ValidationUtil.isBlank(nominees)) {
            ValidationUtil.error(this, "Nominees field cannot be empty."); return false;
        }
        try {
            double total = 0;
            for (String part : nominees.split(",")) {
                String[] kv = part.trim().split(":");
                if (kv.length != 2) throw new IllegalArgumentException();
                double pct = Double.parseDouble(kv[1].trim());
                if (pct <= 0) { ValidationUtil.error(this, "Each nominee percentage must be > 0."); return false; }
                total += pct;
            }
            if (Math.abs(total - 100.0) > 0.01) {
                ValidationUtil.error(this, "Nominee percentages must add up to 100. Current total: " + total + "%");
                return false;
            }
        } catch (Exception ex) {
            ValidationUtil.error(this, "Nominees format must be: Name:Percentage,Name:Percentage (e.g. John:60,Jane:40)");
            return false;
        }
        return true;
    }

    // ── Build nominee list ────────────────────────────────────────────────

    private java.util.List<Document> buildNomineeList(String nominees) {
        java.util.List<Document> list = new java.util.ArrayList<>();
        for (String part : nominees.split(",")) {
            String[] kv = part.trim().split(":");
            list.add(new Document("name", kv[0].trim())
                    .append("percentage", Double.parseDouble(kv[1].trim())));
        }
        return list;
    }

    // ── CRUD ──────────────────────────────────────────────────────────────

    void insertData() {
        if (checkTimeout()) return;
        if (!validateInsert()) return;

        String status = (String) statusBox.getSelectedItem();
        Document agent = new Document("agent_id", SessionManager.getUserId())
                .append("name", SessionManager.getUsername());

        Document policy = new Document("policy_id", idField.getText().trim())
                .append("policyholder_id",  holderIdField.getText().trim())
                .append("policy_type",       typeField.getText().trim())
                .append("premium_amount",    ValidationUtil.parseDoubleSafe(premiumField.getText()))
                .append("sum_assured",       ValidationUtil.parseDoubleSafe(sumAssuredField.getText()))
                .append("policy_start_date", startDateField.getText().trim())
                .append("policy_end_date",   endDateField.getText().trim())
                .append("policy_status",     status)
                .append("nominees",          buildNomineeList(nomineesField.getText().trim()))
                .append("agent",             agent);

        collection.insertOne(policy);
        ValidationUtil.info(this, "Policy inserted successfully.");
        loadData();
    }

    void loadData() {
        if (checkTimeout()) return;
        model.setRowCount(0);

        // RBAC: POLICYHOLDER sees only their policies.
        Document filter = new Document();
        if (SessionManager.isPolicyholder()) {
            filter.append("policyholder_id", SessionManager.getPolicyholderId());
        }

        for (Document d : collection.find(filter)) {
            model.addRow(new Object[]{
                    d.getString("policy_id"),
                    d.getString("policyholder_id"),
                    d.getString("policy_type"),
                    d.get("premium_amount"),
                    d.get("sum_assured"),
                    d.getString("policy_start_date"),
                    d.getString("policy_end_date"),
                    d.getString("policy_status")
            });
        }
    }

    void updateData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter the Policy ID to update."); return;
        }
        if (collection.find(new Document("policy_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No policy found with ID '" + pid + "'."); return;
        }
        // Constraint #11: validate new status.
        String newStatus = (String) statusBox.getSelectedItem();
        Document set = new Document("policy_status", newStatus);

        // Optionally update premium / sum_assured with re-validation.
        String premStr = premiumField.getText().trim();
        String sumStr  = sumAssuredField.getText().trim();
        if (!premStr.isEmpty() && !sumStr.isEmpty()) {
            double premium   = ValidationUtil.parseDoubleSafe(premStr);
            double sumAssured = ValidationUtil.parseDoubleSafe(sumStr);
            if (premium <= 0) { ValidationUtil.error(this, "Premium must be > 0."); return; }
            if (sumAssured <= premium) { ValidationUtil.error(this, "Sum Assured must be > Premium."); return; }
            set.append("premium_amount", premium).append("sum_assured", sumAssured);
        }
        collection.updateOne(new Document("policy_id", pid), new Document("$set", set));
        ValidationUtil.info(this, "Policy updated successfully.");
        loadData();
    }

    void deleteData() {
        if (checkTimeout()) return;
        String pid = idField.getText().trim();
        if (ValidationUtil.isBlank(pid)) {
            ValidationUtil.error(this, "Enter the Policy ID to delete."); return;
        }
        if (collection.find(new Document("policy_id", pid)).first() == null) {
            ValidationUtil.warn(this, "No policy found with ID '" + pid + "'."); return;
        }
        if (!ValidationUtil.confirm(this, "Delete policy '" + pid + "'?")) return;
        collection.deleteOne(new Document("policy_id", pid));
        ValidationUtil.info(this, "Policy deleted.");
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
