package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;

/**
 * AgentForm — CRUD interface for the Agents collection.
 *
 * Applied Constraints:
 *  C-A1 : agent_id must be unique (unique index)
 *  C-A2 : name cannot be empty
 *  C-A3 : phone must be exactly 10 digits and unique (unique index)
 *  C-A4 : email must follow standard format and be unique (unique index)
 *  C-A5 : license_number cannot be empty and must be unique (unique index)
 *  C-A6 : commission_rate must be a positive integer (percentage, 1–50)
 *
 * NoSQL Pattern:
 *  - Agents are stored in a standalone Agents collection for independent
 *    management (hire, terminate, update contact details).
 *  - Agent details are also embedded inside each Policy document as
 *    agent: {agent_id, name} for single-query retrieval without joins.
 *  - On update, the embedded agent.name inside all linked Policies is
 *    refreshed (dual-write pattern).
 *  - Indexed on license_number for regulatory lookup queries.
 */
public class AgentForm extends JFrame {

    private static final String[] STATUSES = {"Active", "Inactive", "Suspended"};

    private JTextField agentId, name, phone, email, licenseNo, commissionRate;
    private JComboBox<String> statusBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;
    private MongoCollection<Document> policyCollection;

    public AgentForm() {
        setTitle("Agents");
        setSize(720, 500);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection       = MongoDBConnection.getDatabase().getCollection("Agents");
        policyCollection = MongoDBConnection.getDatabase().getCollection("Policies");

        // C-A1: unique index on agent_id
        collection.createIndex(new Document("agent_id", 1),       new IndexOptions().unique(true));
        // C-A3: unique phone
        collection.createIndex(new Document("phone", 1),          new IndexOptions().unique(true));
        // C-A4: unique email
        collection.createIndex(new Document("email", 1),          new IndexOptions().unique(true));
        // C-A5: unique license_number + lookup index
        collection.createIndex(new Document("license_number", 1), new IndexOptions().unique(true));

        // --- Labels & Fields ---
        addLabel("Agent ID:",        20,  20); agentId        = addField(140,  20, 110);
        addLabel("Name:",            20,  55); name           = addField(140,  55, 200);
        addLabel("Phone:",           20,  90); phone          = addField(140,  90, 130);
        addLabel("Email:",           20, 125); email          = addField(140, 125, 230);
        addLabel("License No:",      20, 160); licenseNo      = addField(140, 160, 160);
        addLabel("Commission (%):",  20, 195); commissionRate = addField(140, 195, 80);
        JLabel hint = new JLabel("(1–50)");
        hint.setBounds(228, 195, 60, 25); add(hint);
        addLabel("Status:",         320, 195);
        statusBox = new JComboBox<>(STATUSES);
        statusBox.setBounds(400, 195, 120, 25); add(statusBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  235, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 235, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 235, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 235, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 235, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Agent ID", "Name", "Phone", "Email", "License No", "Commission %", "Status"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 275, 670, 190);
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

        Document doc = new Document("agent_id",        agentId.getText().trim())
                .append("name",           name.getText().trim())
                .append("phone",          phone.getText().trim())
                .append("email",          email.getText().trim())
                .append("license_number", licenseNo.getText().trim())
                .append("commission_rate", Integer.parseInt(commissionRate.getText().trim()))
                .append("status",         (String) statusBox.getSelectedItem());

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Agent added successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this,
                    "Duplicate Agent ID, Phone, Email, or License Number.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("agent_id"),
                    d.getString("name"),
                    d.getString("phone"),
                    d.getString("email"),
                    d.getString("license_number"),
                    d.getInteger("commission_rate"),
                    d.getString("status")
            });
        }
    }

    void updateData() {
        if (!validateInputs()) return;

        String aid  = agentId.getText().trim();
        String nm   = name.getText().trim();
        int    rate = Integer.parseInt(commissionRate.getText().trim());

        collection.updateOne(
                Filters.eq("agent_id", aid),
                Updates.combine(
                        Updates.set("name",            nm),
                        Updates.set("phone",           phone.getText().trim()),
                        Updates.set("email",           email.getText().trim()),
                        Updates.set("license_number",  licenseNo.getText().trim()),
                        Updates.set("commission_rate", rate),
                        Updates.set("status",          (String) statusBox.getSelectedItem())
                )
        );

        // Dual-write: refresh embedded agent.name in all linked Policies
        policyCollection.updateMany(
                Filters.eq("agent.agent_id", aid),
                Updates.set("agent.name", nm)
        );

        JOptionPane.showMessageDialog(this, "Agent updated (and linked policy records refreshed).");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(agentId.getText(), "Agent");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        // Warn if agent is linked to active policies
        long linkedCount = policyCollection.countDocuments(
                Filters.eq("agent.agent_id", agentId.getText().trim()));
        if (linkedCount > 0) {
            int confirm = JOptionPane.showConfirmDialog(this,
                    "Agent is linked to " + linkedCount + " policy/policies.\n"
                    + "Deleting the agent will leave those policies without an agent reference.\nProceed?",
                    "Linked Policies Warning", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (confirm != JOptionPane.YES_OPTION) return;
        } else {
            int confirm = JOptionPane.showConfirmDialog(this,
                    "Delete agent '" + agentId.getText().trim() + "'?",
                    "Confirm Delete", JOptionPane.YES_NO_OPTION);
            if (confirm != JOptionPane.YES_OPTION) return;
        }

        collection.deleteOne(Filters.eq("agent_id", agentId.getText().trim()));
        JOptionPane.showMessageDialog(this, "Agent deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        String rateErr = Validator.validatePositiveInteger(commissionRate.getText(), "Commission Rate");
        if (rateErr == null) {
            int v = Integer.parseInt(commissionRate.getText().trim());
            if (v > 50) rateErr = "Commission Rate cannot exceed 50%.";
        }
        return !Validator.hasErrors(this,
                Validator.validateId(agentId.getText(), "Agent"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                Validator.validatePhone(phone.getText()),
                Validator.validateEmail(email.getText()),
                Validator.validateNotEmpty(licenseNo.getText(), "License Number"),
                rateErr
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        agentId       .setText(String.valueOf(model.getValueAt(row, 0)));
        name          .setText(String.valueOf(model.getValueAt(row, 1)));
        phone         .setText(String.valueOf(model.getValueAt(row, 2)));
        email         .setText(String.valueOf(model.getValueAt(row, 3)));
        licenseNo     .setText(String.valueOf(model.getValueAt(row, 4)));
        commissionRate.setText(String.valueOf(model.getValueAt(row, 5)));
        String st = String.valueOf(model.getValueAt(row, 6));
        for (int i = 0; i < statusBox.getItemCount(); i++) {
            if (statusBox.getItemAt(i).equals(st)) { statusBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{agentId, name, phone, email, licenseNo, commissionRate})
            f.setText("");
        statusBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
