package com.mycompany.icps;

import javax.swing.*;

public class Main {
    public static void main(String[] args) {

        JFrame frame = new JFrame("ICPS System");
        frame.setSize(400, 300);
        frame.setLayout(null);

        JButton phBtn = new JButton("Policyholders");
        phBtn.setBounds(100, 30, 200, 30);
        frame.add(phBtn);

        JButton spBtn = new JButton("Service Providers");
        spBtn.setBounds(100, 70, 200, 30);
        frame.add(spBtn);

        JButton policyBtn = new JButton("Policies");
        policyBtn.setBounds(100, 110, 200, 30);
        frame.add(policyBtn);

        JButton claimBtn = new JButton("Claims");
        claimBtn.setBounds(100, 150, 200, 30);
        frame.add(claimBtn);

        JButton assessorBtn = new JButton("Assessors");
        assessorBtn.setBounds(100, 190, 200, 30);
        frame.add(assessorBtn);

        phBtn.addActionListener(e -> new PolicyholderForm());
        spBtn.addActionListener(e -> new ServiceProviderForm());
        policyBtn.addActionListener(e -> new PolicyForm());
        claimBtn.addActionListener(e -> new ClaimForm());
        assessorBtn.addActionListener(e -> new AssessorForm());

        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
    }
}