package com.mycompany.icps;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import com.mongodb.client.*;
import org.bson.Document;
import java.util.*;

public class PolicyForm extends JFrame {

    JTextField id, holderId, type;
    JTable table;
    DefaultTableModel model;
    MongoCollection<Document> collection;

    public PolicyForm() {
        setTitle("Policies");
        setSize(600,400);
        setLayout(null);

        collection = MongoDBConnection.getDatabase().getCollection("Policies");

        id = new JTextField(); id.setBounds(20,20,100,25); add(id);
        holderId = new JTextField(); holderId.setBounds(130,20,100,25); add(holderId);
        type = new JTextField(); type.setBounds(240,20,100,25); add(type);

        JButton insert = new JButton("Insert"); insert.setBounds(20,60,80,25); add(insert);
        JButton view = new JButton("View"); view.setBounds(110,60,80,25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200,60,90,25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300,60,90,25); add(delete);

        model = new DefaultTableModel(new String[]{"ID","Holder","Type"},0);
        table = new JTable(model);
        add(new JScrollPane(table)).setBounds(20,100,540,200);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    void insertData() {
        Document agent = new Document("agent_id", "A1").append("name", "Agent");

        Document policy = new Document("policy_id", id.getText())
                .append("policyholder_id", holderId.getText())
                .append("policy_type", type.getText())
                .append("agent", agent);

        collection.insertOne(policy);
        JOptionPane.showMessageDialog(this, "Inserted");
        loadData();
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("policy_id"),
                    d.getString("policyholder_id"),
                    d.getString("policy_type")
            });
        }
    }

    void updateData() {
        collection.updateOne(
                new Document("policy_id", id.getText()),
                new Document("$set", new Document("policy_type", type.getText()))
        );
        JOptionPane.showMessageDialog(this, "Updated");
        loadData();
    }

    void deleteData() {
        collection.deleteOne(new Document("policy_id", id.getText()));
        JOptionPane.showMessageDialog(this, "Deleted");
         loadData();
    }
}