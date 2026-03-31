package com.mycompany.icps;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

import org.bson.Document;

import com.mongodb.client.MongoCollection;

public class ServiceProviderForm extends JFrame {

    JTextField id, name, type, phone;
    JTable table;
    DefaultTableModel model;
    MongoCollection<Document> collection;

    public ServiceProviderForm() {
        setTitle("Service Providers");
        setSize(600, 400);
        setLayout(null);

        collection = MongoDBConnection.getDatabase().getCollection("ServiceProviders");

        id = new JTextField(); id.setBounds(20,20,100,25); add(id);
        name = new JTextField(); name.setBounds(130,20,100,25); add(name);
        type = new JTextField(); type.setBounds(240,20,100,25); add(type);
        phone = new JTextField(); phone.setBounds(350,20,150,25); add(phone);

        JButton insert = new JButton("Insert"); insert.setBounds(20,60,80,25); add(insert);
        JButton view = new JButton("View"); view.setBounds(110,60,80,25); add(view);
        JButton update = new JButton("Update"); update.setBounds(200,60,90,25); add(update);
        JButton delete = new JButton("Delete"); delete.setBounds(300,60,90,25); add(delete);

        model = new DefaultTableModel(new String[]{"ID","Name","Type","Phone"},0);
        table = new JTable(model);
        JScrollPane sp = new JScrollPane(table);
        sp.setBounds(20,100,540,200);
        add(sp);

        insert.addActionListener(e -> insertData());
        view.addActionListener(e -> loadData());
        update.addActionListener(e -> updateData());
        delete.addActionListener(e -> deleteData());

        setVisible(true);
    }

    void insertData() {
        collection.insertOne(new Document("provider_id", id.getText())
                .append("name", name.getText())
                .append("provider_type", type.getText())
                .append("phone", phone.getText()));
        JOptionPane.showMessageDialog(this, "Inserted");
        loadData();
    }

    void loadData() {
        model.setRowCount(0);
        for (Document d : collection.find()) {
            model.addRow(new Object[]{
                    d.getString("provider_id"),
                    d.getString("name"),
                    d.getString("provider_type"),
                    d.getString("phone")
            });
        }
    }

    void updateData() {
        collection.updateOne(
                new Document("provider_id", id.getText()),
                new Document("$set", new Document("phone", phone.getText()))
        );
        JOptionPane.showMessageDialog(this, "Updated");
        loadData();
    }

    void deleteData() {
        collection.deleteOne(new Document("provider_id", id.getText()));
        JOptionPane.showMessageDialog(this, "Deleted");
        loadData();
    }
}