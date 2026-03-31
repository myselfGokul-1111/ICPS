package com.mycompany.icps;

import javax.swing.*;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

/**
 * LoginForm — authenticates users and starts a session.
 *
 * Security constraints satisfied:
 *  #21 Passwords are stored hashed (PasswordUtil); never compared plain-text.
 *  #2  Max 5 failed login attempts → account locked.
 *  #4  RBAC: role loaded from DB and stored in SessionManager.
 *
 * Users collection document shape:
 * {
 *   user_id: "U101",
 *   username: "admin",
 *   password: "<hashed>",
 *   role: "ADMIN",           // ADMIN | AGENT | POLICYHOLDER
 *   policyholder_id: "PH01", // only for POLICYHOLDER role
 *   locked: false
 * }
 */
public class LoginForm extends JFrame {

    // In-memory failed-attempt counter (persists across attempts in one session).
    // For multi-session locking, store failed_attempts in the DB document.
    private static final Map<String, Integer> failedAttempts = new HashMap<>();
    private static final int MAX_ATTEMPTS = 5;

    private JTextField  usernameField;
    private JPasswordField passwordField;
    private JLabel statusLabel;

    public LoginForm() {
        setTitle("ICPS — Login");
        setSize(360, 240);
        setLayout(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        add(new JLabel("Username:")).setBounds(40, 40, 90, 25);
        usernameField = new JTextField();
        usernameField.setBounds(140, 40, 160, 25);
        add(usernameField);

        add(new JLabel("Password:")).setBounds(40, 80, 90, 25);
        passwordField = new JPasswordField();
        passwordField.setBounds(140, 80, 160, 25);
        add(passwordField);

        JButton loginBtn = new JButton("Login");
        loginBtn.setBounds(120, 130, 100, 30);
        add(loginBtn);

        statusLabel = new JLabel("");
        statusLabel.setForeground(Color.RED);
        statusLabel.setBounds(40, 170, 280, 20);
        add(statusLabel);

        loginBtn.addActionListener(e -> attemptLogin());

        // Allow Enter key to trigger login
        getRootPane().setDefaultButton(loginBtn);

        setVisible(true);
    }

    private void attemptLogin() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (ValidationUtil.isBlank(username) || ValidationUtil.isBlank(password)) {
            statusLabel.setText("Username and password are required.");
            return;
        }

        // Constraint #2: Check if account is already locked in memory.
        int attempts = failedAttempts.getOrDefault(username, 0);
        if (attempts >= MAX_ATTEMPTS) {
            statusLabel.setText("Account locked. Contact administrator.");
            return;
        }

        MongoCollection<Document> users =
                MongoDBConnection.getDatabase().getCollection("Users");

        Document user = users.find(new Document("username", username)).first();

        if (user == null) {
            recordFailure(username);
            return;
        }

        // Constraint #2: Check DB-level lock flag.
        Boolean locked = user.getBoolean("locked");
        if (Boolean.TRUE.equals(locked)) {
            statusLabel.setText("Account is locked. Contact administrator.");
            return;
        }

        String storedHash = user.getString("password");

        // Constraint #21: Compare using hash, never plain-text.
        if (!PasswordUtil.verify(password, storedHash)) {
            recordFailure(username);

            // After MAX_ATTEMPTS, set locked=true in DB as well.
            int newAttempts = failedAttempts.get(username);
            if (newAttempts >= MAX_ATTEMPTS) {
                users.updateOne(
                        new Document("username", username),
                        new Document("$set", new Document("locked", true))
                );
                statusLabel.setText("Too many failures. Account locked.");
            }
            return;
        }

        // Success — clear failure counter, start session.
        failedAttempts.remove(username);

        String role            = user.getString("role");
        String userId          = user.getString("user_id");
        String policyholderId  = user.getString("policyholder_id"); // may be null

        SessionManager.login(userId, username, role, policyholderId);

        dispose();
        new Main(); // open main menu
    }

    private void recordFailure(String username) {
        int n = failedAttempts.getOrDefault(username, 0) + 1;
        failedAttempts.put(username, n);
        int remaining = MAX_ATTEMPTS - n;
        if (remaining > 0) {
            statusLabel.setText("Invalid credentials. " + remaining + " attempt(s) left.");
        } else {
            statusLabel.setText("Account locked after too many failures.");
        }
    }
}
