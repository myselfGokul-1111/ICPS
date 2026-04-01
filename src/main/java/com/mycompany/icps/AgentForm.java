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
 * Why standalone (not embedded in Policies)?
 *   An agent manages MANY policies. Embedding agent details inside every
 *   policy document would duplicate data and make updates (e.g. phone change)
 *   require touching every policy document. The referencing pattern is used:
 *   Policies store only agent_id; this form holds the canonical agent record.
 *
 * Applied Constraints:
 *  CA1 : agent_id must be unique (unique index)
 *  CA2 : name cannot be empty
 *  CA3 : phone must be exactly 10 digits and unique (unique index)
 *  CA4 : email must be valid format and unique (unique index)
 *  CA5 : commission_percentage must be between 1 and 30 (business rule)
 *
 * NoSQL Pattern: Referenced document — Policies.agent_id → Agents.agent_id
 */
public class AgentForm extends JFrame {

    private JTextField id, name, phone, email, branch, commission;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public AgentForm() {
        setTitle("Agents");
        setSize(700, 460);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("Agents");

        // Unique indexes (CA1, CA3, CA4)
        collection.createIndex(new Document("agent_id", 1), new IndexOptions().unique(true));
        collection.createIndex(new Document("phone",    1), new IndexOptions().unique(true));
        collection.createIndex(new Document("email",    1), new IndexOptions().unique(true));
        // Index on branch: common filter — "find all agents in a branch"
        collection.createIndex(new Document("branch", 1));

        // --- Labels & Fields ---
        addLabel("Agent ID:",     20,  20); id         = addField(140,  20, 110);
        addLabel("Name:",         20,  55); name       = addField(140,  55, 200);
        addLabel("Phone:",        20,  90); phone      = addField(140,  90, 130);
        addLabel("Email:",        20, 125); email      = addField(140, 125, 220);
        addLabel("Branch:",       20, 160); branch     = addField(140, 160, 160);
        addLabel("Commission %:", 20, 195); commission = addField(140, 195,  70);
        JLabel hint = new JLabel("(1–30)"); hint.setBounds(220, 195, 60, 25); add(hint);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  230, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 230, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 230, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 230, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 230, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Agent ID", "Name", "Phone", "Email", "Branch", "Commission %"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 268, 650, 160);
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

        Document doc = new Document("agent_id",   id.getText().trim())
                .append("name",       name.getText().trim())
                .append("phone",      phone.getText().trim())
                .append("email",      email.getText().trim())
                .append("branch",     branch.getText().trim())
                .append("commission_percentage", Integer.parseInt(commission.getText().trim()));

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Agent inserted successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Agent ID, Phone, or Email.",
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
                    d.getString("branch"),
                    d.getInteger("commission_percentage")
            });
        }
    }

    void updateData() {
        if (!validateInputs()) return;

        collection.updateOne(
                Filters.eq("agent_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("phone",                 phone.getText().trim()),
                        Updates.set("email",                 email.getText().trim()),
                        Updates.set("branch",                branch.getText().trim()),
                        Updates.set("commission_percentage", Integer.parseInt(commission.getText().trim()))
                )
        );
        JOptionPane.showMessageDialog(this, "Agent updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Agent");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete agent '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("agent_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Agent deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        String commErr = null;
        String commStr = commission.getText().trim();
        if (commStr.isEmpty()) {
            commErr = "Commission % is required.";
        } else {
            try {
                int c = Integer.parseInt(commStr);
                if (c < 1 || c > 30) commErr = "Commission % must be between 1 and 30.";
            } catch (NumberFormatException e) {
                commErr = "Commission % must be a valid integer.";
            }
        }
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Agent"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                Validator.validatePhone(phone.getText()),
                Validator.validateEmail(email.getText()),
                commErr
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id        .setText(String.valueOf(model.getValueAt(row, 0)));
        name      .setText(String.valueOf(model.getValueAt(row, 1)));
        phone     .setText(String.valueOf(model.getValueAt(row, 2)));
        email     .setText(String.valueOf(model.getValueAt(row, 3)));
        branch    .setText(String.valueOf(model.getValueAt(row, 4)));
        commission.setText(String.valueOf(model.getValueAt(row, 5)));
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, name, phone, email, branch, commission})
            f.setText("");
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 125, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
