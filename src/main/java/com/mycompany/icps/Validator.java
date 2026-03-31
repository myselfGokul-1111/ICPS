package com.mycompany.icps;

import java.util.regex.Pattern;

/**
 * Central validation utility for all ICPS form inputs.
 * Enforces business rules and data integrity constraints.
 */
public class Validator {

    // Regex patterns
    private static final Pattern PHONE_PATTERN   = Pattern.compile("^\\d{10}$");
    private static final Pattern EMAIL_PATTERN   = Pattern.compile(
            "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern ID_PATTERN      = Pattern.compile("^[A-Za-z0-9_-]{2,20}$");

    /**
     * Returns null if valid; otherwise returns an error message.
     */

    public static String validatePhone(String phone) {
        if (phone == null || phone.isBlank()) return "Phone number is required.";
        if (!PHONE_PATTERN.matcher(phone.trim()).matches())
            return "Phone must be exactly 10 digits.";
        return null;
    }

    public static String validateEmail(String email) {
        if (email == null || email.isBlank()) return "Email is required.";
        if (!EMAIL_PATTERN.matcher(email.trim()).matches())
            return "Email format is invalid.";
        return null;
    }

    public static String validateId(String id, String label) {
        if (id == null || id.isBlank()) return label + " ID is required.";
        if (!ID_PATTERN.matcher(id.trim()).matches())
            return label + " ID must be 2–20 alphanumeric characters.";
        return null;
    }

    public static String validateNotEmpty(String value, String label) {
        if (value == null || value.isBlank()) return label + " cannot be empty.";
        return null;
    }

    public static String validatePositiveInteger(String value, String label) {
        if (value == null || value.isBlank()) return label + " is required.";
        try {
            int v = Integer.parseInt(value.trim());
            if (v <= 0) return label + " must be a positive number.";
        } catch (NumberFormatException e) {
            return label + " must be a valid integer.";
        }
        return null;
    }

    /**
     * Show all errors in a dialog. Returns true if there are errors.
     */
    public static boolean hasErrors(javax.swing.JFrame parent, String... errors) {
        StringBuilder sb = new StringBuilder();
        for (String e : errors) {
            if (e != null) sb.append("• ").append(e).append("\n");
        }
        if (sb.length() > 0) {
            javax.swing.JOptionPane.showMessageDialog(parent,
                    sb.toString(), "Validation Error",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
            return true;
        }
        return false;
    }
}
