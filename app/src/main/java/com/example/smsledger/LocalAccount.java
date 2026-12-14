package com.example.smsledger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class LocalAccount {
    private static final int ITERATIONS = 310000;
    private final SharedPreferences preferences;
    private static volatile boolean unlocked;

    LocalAccount(Context context) {
        this(context, "local_account");
    }

    LocalAccount(Context context, String preferenceName) {
        preferences = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE);
    }

    boolean exists() {
        return preferences.contains("username");
    }

    void create(String username, char[] password) {
        synchronized (LocalAccount.class) {
            username = username.trim();
            if (exists()) throw new IllegalStateException("A local account already exists.");
            validate(username, password);
            saveCredentials(username, password);
        }
    }

    private void validate(String username, char[] password) {
        if (username.isEmpty() || username.length() > 64 || password.length < 8 || password.length > 256) {
            throw new IllegalArgumentException("Enter a username and a password of 8 to 256 characters.");
        }
    }

    private void saveCredentials(String username, char[] password) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String algorithm = Build.VERSION.SDK_INT >= 26 ? "PBKDF2WithHmacSHA256" : "PBKDF2WithHmacSHA1";
        byte[] hash = derive(password, salt, algorithm, ITERATIONS);
        try {
            VerifierProtection.Protected protectedHash = VerifierProtection.encrypt(hash);
            if (!preferences.edit().putString("username", username)
                    .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString("protected_hash", Base64.encodeToString(protectedHash.ciphertext, Base64.NO_WRAP))
                    .putString("hash_iv", Base64.encodeToString(protectedHash.iv, Base64.NO_WRAP))
                    .remove("hash").putString("algorithm", algorithm).putInt("iterations", ITERATIONS).commit()) {
                throw new IllegalStateException("Could not save the local account.");
            }
        } finally {
            Arrays.fill(hash, (byte) 0);
        }
    }

    boolean verify(String username, char[] password) {
        if (!exists()) return false;
        try {
            byte[] salt = Base64.decode(preferences.getString("salt", ""), Base64.NO_WRAP);
            byte[] expected = readVerifier();
            String algorithm = preferences.getString("algorithm", "");
            int iterations = preferences.getInt("iterations", 0);
            if (salt.length != 16 || expected.length != 32 || iterations < 100000 || iterations > 2000000 ||
                    !(algorithm.equals("PBKDF2WithHmacSHA256") || algorithm.equals("PBKDF2WithHmacSHA1"))) {
                throw new IllegalStateException("Local account data is invalid.");
            }
            byte[] actual = derive(password, salt, algorithm, iterations);
            boolean matches = MessageDigest.isEqual(expected, actual) &&
                    preferences.getString("username", "").equals(username.trim());
            Arrays.fill(actual, (byte) 0);
            return matches;
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Local account data is invalid.", e);
        }
    }

    private byte[] readVerifier() {
        if (!preferences.contains("protected_hash")) {
            return Base64.decode(preferences.getString("hash", ""), Base64.NO_WRAP);
        }
        byte[] ciphertext = Base64.decode(preferences.getString("protected_hash", ""), Base64.NO_WRAP);
        byte[] iv = Base64.decode(preferences.getString("hash_iv", ""), Base64.NO_WRAP);
        if (iv.length != 12 || ciphertext.length != 48) throw new IllegalStateException("Local account data is invalid.");
        return VerifierProtection.decrypt(ciphertext, iv);
    }

    boolean needsProtectionUpgrade() {
        return exists() && !preferences.contains("protected_hash");
    }

    void protectLegacyVerifier() {
        if (!needsProtectionUpgrade()) return;
        byte[] hash = readVerifier();
        if (hash.length != 32) throw new IllegalStateException("Local account data is invalid.");
        try {
            VerifierProtection.Protected protectedHash = VerifierProtection.encrypt(hash);
            if (!preferences.edit()
                    .putString("protected_hash", Base64.encodeToString(protectedHash.ciphertext, Base64.NO_WRAP))
                    .putString("hash_iv", Base64.encodeToString(protectedHash.iv, Base64.NO_WRAP))
                    .remove("hash").commit()) {
                throw new IllegalStateException("Could not upgrade local login protection.");
            }
        } finally {
            Arrays.fill(hash, (byte) 0);
        }
    }

    String username() {
        return preferences.getString("username", "");
    }

    boolean changeCredentials(char[] currentPassword, String newUsername, char[] newPassword) {
        synchronized (LocalAccount.class) {
            return changeCredentialsLocked(currentPassword, newUsername, newPassword);
        }
    }

    private boolean changeCredentialsLocked(char[] currentPassword, String newUsername, char[] newPassword) {
        if (!exists()) throw new IllegalStateException("Local account is missing.");
        if (remainingLockoutMillis() > 0) throw new IllegalStateException(lockoutMessage());
        if (!verify(username(), currentPassword)) {
            recordFailedAttempt();
            return false;
        }
        String name = newUsername.trim();
        if (newPassword.length == 0) {
            if (name.isEmpty() || name.length() > 64) throw new IllegalArgumentException("Enter a valid username.");
            protectLegacyVerifier();
            recordSuccess();
            if (!preferences.edit().putString("username", name).commit()) {
                throw new IllegalStateException("Could not save the username.");
            }
        } else {
            validate(name, newPassword);
            recordSuccess();
            saveCredentials(name, newPassword);
        }
        return true;
    }

    boolean removeWithPassword(char[] password) {
        synchronized (LocalAccount.class) {
            if (!exists()) throw new IllegalStateException("Local account is missing.");
            if (remainingLockoutMillis() > 0) throw new IllegalStateException(lockoutMessage());
            if (!verify(username(), password)) {
                recordFailedAttempt();
                return false;
            }
            removeForReset();
            return true;
        }
    }

    void removeForReset() {
        synchronized (LocalAccount.class) {
            lock();
            if (!preferences.edit().clear().commit()) {
                throw new IllegalStateException("Could not remove the local login account. Restart the app and check its status.");
            }
        }
    }

    boolean biometricEnabled() {
        return preferences.getBoolean("biometric", false);
    }

    long remainingLockoutMillis() {
        return Math.max(0, preferences.getLong("locked_until", 0) - System.currentTimeMillis());
    }

    String lockoutMessage() {
        long seconds = (remainingLockoutMillis() + 999) / 1000;
        return "Too many attempts. Try again in " + seconds + " seconds.";
    }

    void recordFailedAttempt() {
        int failures = Math.min(20, preferences.getInt("failures", 0) + 1);
        SharedPreferences.Editor editor = preferences.edit().putInt("failures", failures);
        if (failures >= 5) {
            long delay = Math.min(86400000L, 30000L << Math.min(11, failures - 5));
            editor.putLong("locked_until", System.currentTimeMillis() + delay);
        }
        if (!editor.commit()) throw new IllegalStateException("Could not save login attempt.");
    }

    void recordSuccess() {
        if (!preferences.edit().remove("failures").remove("locked_until").commit()) {
            throw new IllegalStateException("Could not save login status.");
        }
    }

    void setBiometricEnabled(boolean enabled) {
        if (!preferences.edit().putBoolean("biometric", enabled).commit()) {
            throw new IllegalStateException("Could not save biometric preference.");
        }
    }

    String lockMode() {
        return preferences.getString("lock_mode", "password");
    }

    void setLockMode(String mode) {
        if (!mode.equals("password") && !mode.equals("device") && !mode.equals("none")) {
            throw new IllegalArgumentException("Invalid lock mode.");
        }
        if (!preferences.edit().putString("lock_mode", mode)
                .putBoolean("stay_signed_in", mode.equals("none")).commit()) {
            throw new IllegalStateException("Could not save app lock setting.");
        }
    }

    boolean canResumeSession() {
        return exists() && lockMode().equals("none") && preferences.getBoolean("stay_signed_in", false);
    }

    void signedIn() {
        synchronized (LocalAccount.class) {
            if (!exists()) throw new IllegalStateException("Local account is missing. Create a new account.");
            if (lockMode().equals("none") && !preferences.edit().putBoolean("stay_signed_in", true).commit()) {
                throw new IllegalStateException("Could not save sign-in status.");
            }
            unlock();
        }
    }

    void signOut() {
        if (!preferences.edit().putBoolean("stay_signed_in", false).commit()) {
            throw new IllegalStateException("Could not lock the app.");
        }
        lock();
    }

    boolean blockScreenshots() {
        return preferences.getBoolean("block_screenshots", true);
    }

    void setBlockScreenshots(boolean block) {
        if (!preferences.edit().putBoolean("block_screenshots", block).commit()) {
            throw new IllegalStateException("Could not save privacy setting.");
        }
    }

    static boolean isUnlocked() { return unlocked; }
    static void unlock() { unlocked = true; }
    static void lock() { unlocked = false; }

    private static byte[] derive(char[] password, byte[] salt, String algorithm, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password protection is unavailable on this device.", e);
        } finally {
            spec.clearPassword();
        }
    }
}
