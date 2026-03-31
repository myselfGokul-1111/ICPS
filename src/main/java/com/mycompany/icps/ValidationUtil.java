package com.mycompany.icps;

import javax.swing.*;
import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * ValidationUtil — centralised validation helpers used by all forms.
 *
 * Constraints covered here:
 *  #1  Phone = 10 digits
 *  #18 Email standard format
 *  #20 (helper: blank check)
 *  Age > 18
 *  Gender ∈ {Male, Female, Other}
 */
public class ValidationUtil {

    public static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yyyy-MM-dd");

    static { DATE_FMT.setLenient(false); }

    // ── Field-level checks ──────────────────────────────────────────────────

    /** Returns true if the string is null or blank after trimming. */
    public static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** Constraint #1 / #20: exactly 10 digits. */
    public static boolean isValidPhone(String phone) {
        return phone != null && phone.trim().matches("\\d{10}");
    }

    /** Constraint #18: standard email format. */
    public static boolean isValidEmail(String email) {
        return email != null && email.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    }

    /** Age > 18. */
    public static boolean isAdult(int age) {
        return age > 18;
    }

    /** Gender constraint. */
    public static boolean isValidGender(String g) {
        return g != null && (g.equals("Male") || g.equals("Female") || g.equals("Other"));
    }

    /** Parse integer safely; returns -1 on failure. */
    public static int parseIntSafe(String s) {
        try { return Integer.parseInt(s.trim()); }
        catch (Exception e) { return -1; }
    }

    /** Parse double safely; returns -1 on failure. */
    public static double parseDoubleSafe(String s) {
        try { return Double.parseDouble(s.trim()); }
        catch (Exception e) { return -1; }
    }

    /** Parse a date string (yyyy-MM-dd); returns null on failure. */
    public static Date parseDateSafe(String s) {
        try { return DATE_FMT.parse(s.trim()); }
        catch (Exception e) { return null; }
    }

    // ── Dialog helpers ──────────────────────────────────────────────────────

    public static void error(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "Validation Error", JOptionPane.ERROR_MESSAGE);
    }

    public static void warn(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "Warning", JOptionPane.WARNING_MESSAGE);
    }

    public static void info(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "Info", JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String msg) {
        return JOptionPane.showConfirmDialog(parent, msg, "Confirm",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }
}
