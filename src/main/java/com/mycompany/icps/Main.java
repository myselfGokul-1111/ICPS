package com.mycompany.icps;

import javax.swing.*;

/**
 * Main — application entry point and main menu.
 *
 * RBAC enforced:
 *  ADMIN       → all buttons visible
 *  AGENT       → Policies + Claims only
 *  POLICYHOLDER → Policies (own) + Claims (own) only
 *
 * Session timeout: a background timer checks inactivity and auto-logs out.
 */
public class Main extends JFrame {

    // Background session-check interval (milliseconds).
    private static final int SESSION_CHECK_INTERVAL_MS = 60_000; // check every minute

    private Timer sessionTimer;

    public Main() {
        setTitle("ICPS System — " + SessionManager.getUsername()
                + " [" + SessionManager.getRole() + "]");
        setSize(420, 360);
        setLayout(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        boolean isAdmin  = SessionManager.isAdmin();
        boolean isAgent  = SessionManager.isAgent(); // ADMIN is also agent-level

        // ── Menu Buttons ──────────────────────────────────────────────────
        JButton phBtn       = new JButton("Policyholders");
        JButton spBtn       = new JButton("Service Providers");
        JButton policyBtn   = new JButton("Policies");
        JButton claimBtn    = new JButton("Claims");
        JButton assessorBtn = new JButton("Assessors");
        JButton logoutBtn   = new JButton("Logout");

        phBtn.setBounds(110, 30, 200, 30);       frame(phBtn);
        spBtn.setBounds(110, 70, 200, 30);        frame(spBtn);
        policyBtn.setBounds(110, 110, 200, 30);   frame(policyBtn);
        claimBtn.setBounds(110, 150, 200, 30);    frame(claimBtn);
        assessorBtn.setBounds(110, 190, 200, 30); frame(assessorBtn);
        logoutBtn.setBounds(110, 270, 200, 30);   frame(logoutBtn);

        // RBAC visibility:
        // ADMIN → all visible
        // AGENT → Policies + Claims (no Policyholders admin, no Service Providers, no Assessors mgmt)
        // POLICYHOLDER → Policies (own) + Claims (own) only
        phBtn.setVisible(isAdmin);
        spBtn.setVisible(isAdmin);
        assessorBtn.setVisible(isAdmin);

        // Policies and Claims visible to all roles.
        policyBtn.setVisible(true);
        claimBtn.setVisible(true);

        // ── Action Listeners ──────────────────────────────────────────────
        phBtn.addActionListener(e       -> { SessionManager.refreshActivity(); new PolicyholderForm(); });
        spBtn.addActionListener(e       -> { SessionManager.refreshActivity(); new ServiceProviderForm(); });
        policyBtn.addActionListener(e   -> { SessionManager.refreshActivity(); new PolicyForm(); });
        claimBtn.addActionListener(e    -> { SessionManager.refreshActivity(); new ClaimForm(); });
        assessorBtn.addActionListener(e -> { SessionManager.refreshActivity(); new AssessorForm(); });
        logoutBtn.addActionListener(e   -> logout());

        // ── Background session-timeout checker ────────────────────────────
        sessionTimer = new Timer(SESSION_CHECK_INTERVAL_MS, e -> {
            if (SessionManager.checkTimeout()) {
                JOptionPane.showMessageDialog(this,
                        "Your session has expired due to inactivity. Please log in again.",
                        "Session Timeout", JOptionPane.WARNING_MESSAGE);
                logout();
            }
        });
        sessionTimer.start();

        setVisible(true);
    }

    private void frame(JButton btn) { add(btn); }

    private void logout() {
        if (sessionTimer != null) sessionTimer.stop();
        SessionManager.logout();
        dispose();
        new LoginForm();
    }

    /** Application entry point. */
    public static void main(String[] args) {
        // Start with the login screen — not the main menu.
        SwingUtilities.invokeLater(LoginForm::new);
    }
}
