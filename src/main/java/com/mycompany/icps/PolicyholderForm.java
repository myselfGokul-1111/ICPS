package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;

public class PolicyholderForm extends JFrame {

    JTextField id, name, phone, email;
    JTable table;
    DefaultTableModel model;
    MongoCollection<Document> collection;

    public PolicyholderForm() {
        setTitle("Policyholders");
        setSize(600, 400);
        setLayout(null);

        MongoDatabase db = MongoDBConnection.getDatabase();
        collection = db.getCollection("Policyholders");

        id = new JTextField(); id.setBounds(20, 20, 100, 25); add(id);
        name = new JTextField(); name.setBounds(140, 20, 100, 25); add(name);
        phone = new JTextField(); phone.setBounds(260, 20, 100, 25); add(phone);
        email = new JTextField(); email.setBounds(380, 20, 150, 25); add(email);

        JButton insert = new JButton("Insert"); insert.setBounds(20, 60, 80, 25); add(insert);
        JButton view = new JButton("View"); insert.setBounds(110, 60, 80, 25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200, 60, 90, 25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300, 60, 90, 25); add(delete);

        model = new DefaultTableModel(new String[]{"ID","Name","Phone","Email"},0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20, 100, 540, 200);
        add(sp);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    void insertData() {
        Document doc = new Document("policyholder_id", id.getText())
                .append("name", name.getText())
                .append("phone", phone.getText())
                .append("email", email.getText());

        collection.insertOne(doc);
        JOptionPane.showMessageDialog(this, "Inserted");
        loadData();
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("policyholder_id"),
                    d.getString("name"),
                    d.getString("phone"),
                    d.getString("email")
            });
        }
    }

    void updateData() {
        collection.updateOne(
                new Document("policyholder_id", id.getText()),
                new Document("$set", new Document("phone", phone.getText()))
        );
        JOptionPane.showMessageDialog(this, "Updated");
        loadData();
    }

    void deleteData() {
        collection.deleteOne(new Document("policyholder_id", id.getText()));
        JOptionPane.showMessageDialog(this, "Deleted");
        loadData();
    }
}