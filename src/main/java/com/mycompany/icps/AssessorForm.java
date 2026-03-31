package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;

/**
 * AssessorForm — CRUD interface for the ClaimAssessors collection.
 *
 * Applied Constraints:
 *  C1 : assessor_id must be unique (unique index)
 *  C2 : Name cannot be empty
 *  C3 : Phone must be exactly 10 digits and unique (unique index)
 *
 * NoSQL Pattern:
 *  - Assessor is a standalone reference document; referenced by Claims
 *    via assessor_id (referencing pattern) to avoid data duplication
 *    across many claim documents.
 */
public class AssessorForm extends JFrame {

    private JTextField id, name, phone, specialization;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public AssessorForm() {
        setTitle("Claim Assessors");
        setSize(660, 430);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("ClaimAssessors");

        // Unique indexes
        collection.createIndex(new Document("assessor_id", 1), new IndexOptions().unique(true));
        collection.createIndex(new Document("phone", 1),       new IndexOptions().unique(true));

        // --- Labels & Fields ---
        addLabel("Assessor ID:",      20,  20); id             = addField(130,  20, 110);
        addLabel("Name:",             20,  55); name           = addField(130,  55, 180);
        addLabel("Phone:",            20,  90); phone          = addField(130,  90, 130);
        addLabel("Specialization:",   20, 125); specialization = addField(130, 125, 200);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  165, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 165, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 165, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 165, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 165, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Assessor ID", "Name", "Phone", "Specialization"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 205, 610, 190);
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

        Document doc = new Document("assessor_id",     id.getText().trim())
                .append("name",           name.getText().trim())
                .append("phone",          phone.getText().trim())
                .append("specialization", specialization.getText().trim());

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Assessor inserted successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Assessor ID or Phone.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("assessor_id"),
                    d.getString("name"),
                    d.getString("phone"),
                    d.getString("specialization")
            });
        }
    }

    void updateData() {
        if (!validateInputs()) return;

        collection.updateOne(
                Filters.eq("assessor_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("phone",          phone.getText().trim()),
                        Updates.set("specialization", specialization.getText().trim())
                )
        );
        JOptionPane.showMessageDialog(this, "Assessor updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Assessor");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete assessor '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("assessor_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Assessor deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Assessor"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                Validator.validatePhone(phone.getText())
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id            .setText(String.valueOf(model.getValueAt(row, 0)));
        name          .setText(String.valueOf(model.getValueAt(row, 1)));
        phone         .setText(String.valueOf(model.getValueAt(row, 2)));
        specialization.setText(String.valueOf(model.getValueAt(row, 3)));
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, name, phone, specialization}) f.setText("");
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 120, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
