package com.mycompany.icps;

/**
 * SessionManager — holds the currently logged-in user's state.
 *
 * Security constraints satisfied:
 *  - Role-Based Access Control (RBAC): role stored here, checked by every form.
 *  - Session timeout: lastActivityTime tracked; checkTimeout() called on every action.
 *  - Max login attempts: failedAttempts tracked per username in LoginForm.
 */
public class SessionManager {

    public enum Role { ADMIN, AGENT, POLICYHOLDER }

    private static String  loggedUserId;
    private static String  loggedUsername;
    private static String  loggedPolicyholderId; // only set when role = POLICYHOLDER
    private static Role    role;
    private static long    lastActivityTime;

    // Auto-logout after 15 minutes of inactivity.
    private static final long TIMEOUT_MS = 15 * 60 * 1000L;

    // ── Login / Logout ──────────────────────────────────────────────────────

    public static void login(String userId, String username, String roleStr, String policyholderId) {
        loggedUserId          = userId;
        loggedUsername        = username;
        role                  = Role.valueOf(roleStr.toUpperCase());
        loggedPolicyholderId  = policyholderId; // null for ADMIN / AGENT
        lastActivityTime      = System.currentTimeMillis();
    }

    public static void logout() {
        loggedUserId         = null;
        loggedUsername       = null;
        role                 = null;
        loggedPolicyholderId = null;
        lastActivityTime     = 0;
    }

    // ── Activity / Timeout ──────────────────────────────────────────────────

    /** Call this at the start of every user-triggered action. */
    public static boolean checkTimeout() {
        if (lastActivityTime == 0) return true; // not logged in
        boolean timedOut = (System.currentTimeMillis() - lastActivityTime) > TIMEOUT_MS;
        if (!timedOut) lastActivityTime = System.currentTimeMillis();
        return timedOut;
    }

    public static void refreshActivity() {
        lastActivityTime = System.currentTimeMillis();
    }

    // ── Accessors ───────────────────────────────────────────────────────────

    public static boolean isLoggedIn()       { return role != null; }
    public static Role    getRole()          { return role; }
    public static String  getUserId()        { return loggedUserId; }
    public static String  getUsername()      { return loggedUsername; }
    public static String  getPolicyholderId(){ return loggedPolicyholderId; }

    public static boolean isAdmin()          { return role == Role.ADMIN; }
    public static boolean isAgent()          { return role == Role.AGENT || role == Role.ADMIN; }
    public static boolean isPolicyholder()   { return role == Role.POLICYHOLDER; }
}
