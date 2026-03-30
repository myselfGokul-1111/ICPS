package com.mycompany.icps;

import javax.swing.*;
import com.mongodb.client.*;
import org.bson.Document;
import java.util.*;

public class ClaimForm extends JFrame {

    JTextField id, policyId, amount;

    public ClaimForm() {
        setTitle("Claims");
        setSize(300, 250);
        setLayout(null);

        id = new JTextField(); id.setBounds(100, 20, 150, 25); add(id);
        policyId = new JTextField(); policyId.setBounds(100, 60, 150, 25); add(policyId);
        amount = new JTextField(); amount.setBounds(100, 100, 150, 25); add(amount);

        add(new JLabel("Claim ID")).setBounds(20,20,80,25);
        add(new JLabel("Policy ID")).setBounds(20,60,80,25);
        add(new JLabel("Amount")).setBounds(20,100,80,25);

        JButton insert = new JButton("Insert");
        insert.setBounds(80, 150, 100, 30);
        add(insert);

        insert.addActionListener(e -> insertClaim());

        setVisible(true);
    }

    void insertClaim() {
        MongoCollection<Document> col =
                MongoDBConnection.getDatabase().getCollection("Claims");

        Document doc = new Document("type", "Bill");

        Document claim = new Document("claim_id", id.getText())
                .append("policy_id", policyId.getText())
                .append("claim_amount", Integer.parseInt(amount.getText()))
                .append("documents", Arrays.asList(doc));

        col.insertOne(claim);
        JOptionPane.showMessageDialog(this, "Claim Added");
        
    }
}