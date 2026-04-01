package com.mycompany.icps;

import javax.swing.*;

/**
 * Main entry point for the ICPS (Insurance Claim Processing System).
 * Opens a dashboard window with navigation to all module forms.
 */
public class Main {
    public static void main(String[] args) {
        // Graceful MongoDB connection cleanup on JVM exit
        Runtime.getRuntime().addShutdownHook(new Thread(MongoDBConnection::close));

        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("ICPS — Insurance Claim Processing System");
            frame.setSize(420, 450);
            frame.setLayout(null);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

            JLabel title = new JLabel("Insurance Claim Processing System", SwingConstants.CENTER);
            title.setBounds(0, 10, 400, 30);
            title.setFont(title.getFont().deriveFont(14f));
            frame.add(title);

            String[] labels = {
                "Policyholders",
                "Service Providers",
                "Policies",
                "Nominees",           // NomineeForm      (C-N1 to C-N6)
                "Premium Payments",   // PremiumPaymentForm (C-PP1 to C-PP6)
                "Claims",
                "Assessors"
            };
            Runnable[] actions = {
                () -> new PolicyholderForm(),
                () -> new ServiceProviderForm(),
                () -> new PolicyForm(),
                () -> new NomineeForm(),
                () -> new PremiumPaymentForm(),
                () -> new ClaimForm(),
                () -> new AssessorForm()
            };

            for (int i = 0; i < labels.length; i++) {
                JButton btn = new JButton(labels[i]);
                btn.setBounds(110, 50 + i * 44, 200, 34);
                final int idx = i;
                btn.addActionListener(e -> actions[idx].run());
                frame.add(btn);
            }

            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}
