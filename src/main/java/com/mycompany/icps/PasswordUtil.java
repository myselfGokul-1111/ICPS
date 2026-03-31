package com.mycompany.icps;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * PasswordUtil — password hashing and verification.
 *
 * Security constraint #21 satisfied: passwords are NEVER stored as plain text.
 * Each password is salted (random 16-byte salt) then SHA-256 hashed.
 * The stored value is:  base64(salt) + ":" + base64(sha256(salt + password))
 *
 * For production use, replace with BCrypt (e.g. jBCrypt library).
 */
public class PasswordUtil {

    private static final int SALT_BYTES = 16;

    /** Hash a plain-text password.  Returns the storable string. */
    public static String hash(String plainPassword) {
        try {
            SecureRandom rng = new SecureRandom();
            byte[] salt = new byte[SALT_BYTES];
            rng.nextBytes(salt);

            byte[] hash = sha256(salt, plainPassword);

            return Base64.getEncoder().encodeToString(salt)
                    + ":" + Base64.getEncoder().encodeToString(hash);
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }

    /** Verify a plain-text password against a stored hash string. */
    public static boolean verify(String plainPassword, String stored) {
        try {
            String[] parts = stored.split(":");
            if (parts.length != 2) return false;

            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] expectedHash = Base64.getDecoder().decode(parts[1]);
            byte[] actualHash   = sha256(salt, plainPassword);

            // Constant-time comparison to prevent timing attacks.
            if (actualHash.length != expectedHash.length) return false;
            int diff = 0;
            for (int i = 0; i < actualHash.length; i++) {
                diff |= actualHash[i] ^ expectedHash[i];
            }
            return diff == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] sha256(byte[] salt, String password) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(salt);
        md.update(password.getBytes("UTF-8"));
        return md.digest();
    }
}
