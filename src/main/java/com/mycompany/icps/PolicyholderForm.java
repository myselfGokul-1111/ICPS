package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;

/**
 * PolicyholderForm — CRUD interface for the Policyholders collection.
 *
 * Applied Constraints:
 *  C1 : policyholder_id must be unique (unique index)
 *  C2 : Name cannot be empty
 *  C3 : Phone must be exactly 10 digits
 *  C4 : Email must follow standard format and be unique (unique index)
 *  C5 : Phone numbers must be unique across users (unique index)
 *
 * Embedded sub-document: address (city, state) — demonstrates NoSQL embedding.
 */
public class PolicyholderForm extends JFrame {

    private JTextField id, name, phone, email, city, state;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public PolicyholderForm() {
        setTitle("Policyholders");
        setSize(680, 460);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("Policyholders");

        // Ensure unique indexes (C1, C4, C5)
        collection.createIndex(
                new Document("policyholder_id", 1),
                new IndexOptions().unique(true));
        collection.createIndex(
                new Document("email", 1),
                new IndexOptions().unique(true));
        collection.createIndex(
                new Document("phone", 1),
                new IndexOptions().unique(true));

        // --- Labels ---
        addLabel("PH ID:",    20,  20);
        addLabel("Name:",     20,  55);
        addLabel("Phone:",    20,  90);
        addLabel("Email:",    20, 125);
        addLabel("City:",     20, 160);
        addLabel("State:",    20, 195);

        // --- Input fields ---
        id    = addField(100,  20, 120);
        name  = addField(100,  55, 200);
        phone = addField(100,  90, 140);
        email = addField(100, 125, 250);
        city  = addField(100, 160, 150);
        state = addField(100, 195, 150);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  235, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 235, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 235, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 235, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 235, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"PH ID", "Name", "Phone", "Email", "City", "State"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 275, 630, 150);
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

        // Check duplicate manually for friendly error (index will also enforce)
        if (collection.find(Filters.eq("policyholder_id", id.getText().trim())).first() != null) {
            JOptionPane.showMessageDialog(this, "Policyholder ID already exists.", "Duplicate", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Embedded address sub-document (NoSQL embedding pattern)
        Document address = new Document("city", city.getText().trim())
                .append("state", state.getText().trim());

        Document doc = new Document("policyholder_id", id.getText().trim())
                .append("name",    name.getText().trim())
                .append("phone",   phone.getText().trim())
                .append("email",   email.getText().trim())
                .append("address", address);               // Embedded sub-document

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Policyholder inserted successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate email or phone: " + ex.getMessage(),
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            Document addr = d.get("address", Document.class);
            model.addRow(new Object[]{
                    d.getString("policyholder_id"),
                    d.getString("name"),
                    d.getString("phone"),
                    d.getString("email"),
                    addr != null ? addr.getString("city")  : "",
                    addr != null ? addr.getString("state") : ""
            });
        }
    }

    void updateData() {
        String err = Validator.validateId(id.getText(), "Policyholder");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }
        if (!validateInputs()) return;

        Document address = new Document("city", city.getText().trim())
                .append("state", state.getText().trim());

        // Only phone, email, and address are updatable (ID is immutable key)
        collection.updateOne(
                Filters.eq("policyholder_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("phone",   phone.getText().trim()),
                        Updates.set("email",   email.getText().trim()),
                        Updates.set("address", address)
                )
        );
        JOptionPane.showMessageDialog(this, "Policyholder updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Policyholder");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete policyholder '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("policyholder_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Policyholder deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Policyholder"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                Validator.validatePhone(phone.getText()),
                Validator.validateEmail(email.getText())
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id   .setText((String) model.getValueAt(row, 0));
        name .setText((String) model.getValueAt(row, 1));
        phone.setText((String) model.getValueAt(row, 2));
        email.setText((String) model.getValueAt(row, 3));
        city .setText((String) model.getValueAt(row, 4));
        state.setText((String) model.getValueAt(row, 5));
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, name, phone, email, city, state}) f.setText("");
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 75, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
