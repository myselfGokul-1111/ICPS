package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import java.util.Arrays;

/**
 * ServiceProviderForm — CRUD interface for the ServiceProviders collection.
 *
 * Applied Constraints:
 *  C19 : provider_id must be unique (unique index)
 *  C20 : approval_status ∈ {Approved, Pending, Rejected}
 *  C3  : Phone must be exactly 10 digits
 *  C2  : Name cannot be empty
 *
 * NoSQL Pattern:
 *  - provider_type is stored as a string enum (Hospital, Clinic, Pharmacy, Lab)
 *  - Indexed on provider_type for query pattern: "find all hospitals"
 */
public class ServiceProviderForm extends JFrame {

    private static final String[] PROVIDER_TYPES  = {"Hospital","Clinic","Pharmacy","Lab","Other"};
    private static final String[] APPROVAL_STATUS = {"Pending","Approved","Rejected"};

    private JTextField id, name, phone;
    private JComboBox<String> typeBox, approvalBox;
    private JTable table;
    private DefaultTableModel model;
    private MongoCollection<Document> collection;

    public ServiceProviderForm() {
        setTitle("Service Providers");
        setSize(680, 440);
        setLayout(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        collection = MongoDBConnection.getDatabase().getCollection("ServiceProviders");

        // Unique index on provider_id (C19)
        collection.createIndex(new Document("provider_id", 1), new IndexOptions().unique(true));
        // Index on provider_type for common filter queries
        collection.createIndex(new Document("provider_type", 1));

        // --- Labels & Fields ---
        addLabel("Provider ID:",  20,  20); id   = addField(130,  20, 110);
        addLabel("Name:",         20,  55); name = addField(130,  55, 200);
        addLabel("Phone:",        20,  90); phone= addField(130,  90, 130);
        addLabel("Type:",         20, 125);
        typeBox = new JComboBox<>(PROVIDER_TYPES);
        typeBox.setBounds(130, 125, 140, 25); add(typeBox);
        addLabel("Approval:",     20, 160);
        approvalBox = new JComboBox<>(APPROVAL_STATUS);
        approvalBox.setBounds(130, 160, 120, 25); add(approvalBox);

        // --- Buttons ---
        JButton insert = new JButton("Insert"); insert.setBounds(20,  200, 90, 28); add(insert);
        JButton view   = new JButton("View");   view  .setBounds(120, 200, 90, 28); add(view);
        JButton update = new JButton("Update"); update.setBounds(220, 200, 90, 28); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(320, 200, 90, 28); add(delete);
        JButton clear  = new JButton("Clear");  clear .setBounds(420, 200, 90, 28); add(clear);

        // --- Table ---
        model = new DefaultTableModel(
                new String[]{"Provider ID", "Name", "Type", "Phone", "Approval"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        table.getSelectionModel().addListSelectionListener(e -> fillFromTable());
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 240, 630, 170);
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

        Document doc = new Document("provider_id",      id.getText().trim())
                .append("name",            name.getText().trim())
                .append("phone",           phone.getText().trim())
                .append("provider_type",   (String) typeBox.getSelectedItem())
                .append("approval_status", (String) approvalBox.getSelectedItem());

        try {
            collection.insertOne(doc);
            JOptionPane.showMessageDialog(this, "Service provider added successfully.");
            clearFields();
            loadData();
        } catch (com.mongodb.MongoWriteException ex) {
            JOptionPane.showMessageDialog(this, "Duplicate Provider ID.",
                    "DB Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void loadData() {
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
        if (!validateInputs()) return;

        collection.updateOne(
                Filters.eq("provider_id", id.getText().trim()),
                Updates.combine(
                        Updates.set("phone",           phone.getText().trim()),
                        Updates.set("provider_type",   (String) typeBox.getSelectedItem()),
                        Updates.set("approval_status", (String) approvalBox.getSelectedItem())
                )
        );
        JOptionPane.showMessageDialog(this, "Service provider updated.");
        loadData();
    }

    void deleteData() {
        String err = Validator.validateId(id.getText(), "Provider");
        if (err != null) { JOptionPane.showMessageDialog(this, err); return; }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Delete provider '" + id.getText().trim() + "'?",
                "Confirm Delete", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        collection.deleteOne(Filters.eq("provider_id", id.getText().trim()));
        JOptionPane.showMessageDialog(this, "Service provider deleted.");
        clearFields();
        loadData();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    boolean validateInputs() {
        return !Validator.hasErrors(this,
                Validator.validateId(id.getText(), "Provider"),
                Validator.validateNotEmpty(name.getText(), "Name"),
                Validator.validatePhone(phone.getText())
        );
    }

    void fillFromTable() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        id   .setText(String.valueOf(model.getValueAt(row, 0)));
        name .setText(String.valueOf(model.getValueAt(row, 1)));
        phone.setText(String.valueOf(model.getValueAt(row, 3)));
        String tp = String.valueOf(model.getValueAt(row, 2));
        for (int i = 0; i < typeBox.getItemCount(); i++) {
            if (typeBox.getItemAt(i).equals(tp)) { typeBox.setSelectedIndex(i); break; }
        }
        String ap = String.valueOf(model.getValueAt(row, 4));
        for (int i = 0; i < approvalBox.getItemCount(); i++) {
            if (approvalBox.getItemAt(i).equals(ap)) { approvalBox.setSelectedIndex(i); break; }
        }
    }

    void clearFields() {
        for (JTextField f : new JTextField[]{id, name, phone}) f.setText("");
        typeBox.setSelectedIndex(0);
        approvalBox.setSelectedIndex(0);
    }

    private JLabel addLabel(String text, int x, int y) {
        JLabel l = new JLabel(text); l.setBounds(x, y, 110, 25); add(l); return l;
    }

    private JTextField addField(int x, int y, int w) {
        JTextField f = new JTextField(); f.setBounds(x, y, w, 25); add(f); return f;
    }
}
