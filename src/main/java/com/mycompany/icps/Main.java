package com.mycompany.icps;

import javax.swing.*;

/**
 * Main entry point for the ICPS (Insurance Claim Processing System).
 * Opens a dashboard window with navigation to all 10 module forms.
 *
 * Collections Summary (10 total):
 *
 * STANDALONE COLLECTIONS (each has its own CRUD form):
 *  1.  Policyholders    - Root entity; referenced by Policies
 *  2.  Policies         - Core entity; embeds agent{}, referenced by Claims
 *  3.  Claims           - Core entity; embeds documents[], claim_history[]
 *  4.  ServiceProviders - Shared across many claims (reference pattern)
 *  5.  ClaimAssessors   - Shared across many claims (reference pattern)
 *  6.  Agents           - One agent manages many policies (reference pattern)
 *  7.  Payments         - Cross-claim finance queries; global payment_id
 *  8.  DocumentStore    - KYC + policy + claim docs in unified registry
 *  9.  Nominees         - Same person may be nominee on multiple policies
 *  10. PremiumPayments  - Cross-policy finance queries; transaction_id unique
 *
 * EMBEDDED DOCUMENTS (managed via parent form, no separate collection UI):
 *  - address{}        embedded in Policyholders  (1-to-1, always fetched together)
 *  - agent{}          embedded in Policies       (snapshot; rarely changes mid-policy)
 *  - documents[]      embedded in Claims         (claim-specific; fetched with claim)
 *  - claim_history[]  embedded in Claims         (audit trail; append-only, capped)
 */
public class Main {
    public static void main(String[] args) {
        Runtime.getRuntime().addShutdownHook(new Thread(MongoDBConnection::close));

        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("ICPS — Insurance Claim Processing System");
            frame.setSize(460, 620);
            frame.setLayout(null);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

            JLabel title = new JLabel("Insurance Claim Processing System", SwingConstants.CENTER);
            title.setBounds(0, 10, 440, 28);
            title.setFont(title.getFont().deriveFont(14f));
            frame.add(title);

            JLabel subtitle = new JLabel("10 Collections  |  MongoDB NoSQL", SwingConstants.CENTER);
            subtitle.setBounds(0, 36, 440, 20);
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
                PolicyholderForm::new,
                PolicyForm::new,
                ClaimForm::new,
                ServiceProviderForm::new,
                AssessorForm::new,
                AgentForm::new,
                PaymentForm::new,
                DocumentStoreForm::new,
                NomineeForm::new,
                PremiumPaymentForm::new
            };

            for (int i = 0; i < labels.length; i++) {
                JButton btn = new JButton(labels[i]);
                btn.setBounds(100, 65 + i * 46, 240, 36);
                final int idx = i;
                btn.addActionListener(e -> actions[idx].run());
                frame.add(btn);
            }

            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}
