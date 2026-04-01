package com.mycompany.icps;

import javax.swing.*;

/**
 * Main entry point for the ICPS (Insurance Claim Processing System).
 * Opens a dashboard window with navigation to all 10 module forms.
 *
 * Collections:
 *  1.  Policyholders       — PolicyholderForm
 *  2.  Policies            — PolicyForm
 *  3.  Claims              — ClaimForm
 *  4.  Service Providers   — ServiceProviderForm
 *  5.  Claim Assessors     — AssessorForm
 *  6.  Agents              — AgentForm          ★ NEW
 *  7.  Payments            — ClaimPaymentForm   ★ NEW (claim settlement payouts)
 *  8.  Document Store      — DocumentStoreForm  ★ NEW
 *  9.  Nominees            — NomineeForm
 *  10. Premium Payments    — PremiumPaymentForm
 */
public class Main {
    public static void main(String[] args) {
        // Graceful MongoDB connection cleanup on JVM exit
        Runtime.getRuntime().addShutdownHook(new Thread(MongoDBConnection::close));

        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("ICPS — Insurance Claim Processing System");
            frame.setSize(420, 560);
            frame.setLayout(null);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

            JLabel title = new JLabel("Insurance Claim Processing System", SwingConstants.CENTER);
            title.setBounds(0, 10, 400, 24);
            title.setFont(title.getFont().deriveFont(14f));
            frame.add(title);

            JLabel subtitle = new JLabel("10 Collections  |  MongoDB NoSQL", SwingConstants.CENTER);
            subtitle.setBounds(0, 36, 400, 18);
            subtitle.setFont(subtitle.getFont().deriveFont(11f));
            frame.add(subtitle);

            String[] labels = {
                "1. Policyholders",
                "2. Policies",
                "3. Claims",
                "4. Service Providers",
                "5. Claim Assessors",
                "6. Agents",
                "7. Payments",
                "8. Document Store",
                "9. Nominees",
                "10. Premium Payments"
            };

            Runnable[] actions = {
                () -> new PolicyholderForm(),
                () -> new PolicyForm(),
                () -> new ClaimForm(),
                () -> new ServiceProviderForm(),
                () -> new AssessorForm(),
                () -> new AgentForm(),          // ★ NEW
                () -> new ClaimPaymentForm(),   // ★ NEW
                () -> new DocumentStoreForm(),  // ★ NEW
                () -> new NomineeForm(),
                () -> new PremiumPaymentForm()
            };

            for (int i = 0; i < labels.length; i++) {
                JButton btn = new JButton(labels[i]);
                btn.setBounds(90, 62 + i * 44, 240, 34);
                final int idx = i;
                btn.addActionListener(e -> actions[idx].run());
                frame.add(btn);
            }

            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}
