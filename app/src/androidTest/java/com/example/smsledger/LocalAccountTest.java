package com.example.smsledger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LocalAccountTest {
    @Test public void passwordsAreSaltedAndLoginAttemptsAreLimited() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String firstName = "auth-test-" + UUID.randomUUID();
        String secondName = firstName + "-second";
        try {
            LocalAccount first = new LocalAccount(context, firstName);
            LocalAccount second = new LocalAccount(context, secondName);
            char[] password = "correct horse".toCharArray();
            first.create("Alice", password);
            second.create("Alice", password);
            SharedPreferences saved = context.getSharedPreferences(firstName, Context.MODE_PRIVATE);
            assertFalse(saved.contains("hash"));
            assertTrue(saved.contains("protected_hash"));
            assertNotEquals(saved.getString("salt", ""), context.getSharedPreferences(secondName, Context.MODE_PRIVATE)
                    .getString("salt", ""));
            assertTrue(first.verify("Alice", password));
            assertFalse(first.verify("Bob", password));
            assertFalse(first.verify("Alice", "wrong password".toCharArray()));
            for (int i = 0; i < 5; i++) first.recordFailedAttempt();
            assertTrue(first.remainingLockoutMillis() > 0);
            first.recordSuccess();
            assertEquals(0, first.remainingLockoutMillis());
            try {
                first.create("Another", password);
                fail("An existing account must not be overwritten");
            } catch (IllegalStateException expected) {
                assertTrue(first.verify("Alice", password));
            }
        } finally {
            context.deleteSharedPreferences(firstName);
            context.deleteSharedPreferences(secondName);
        }
    }

    @Test public void rejectsShortPasswordsAndCorruptAccountData() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "auth-test-" + UUID.randomUUID();
        try {
            LocalAccount account = new LocalAccount(context, name);
            try {
                account.create("Alice", "short".toCharArray());
                fail("Short passwords must be rejected");
            } catch (IllegalArgumentException expected) {
                assertFalse(account.exists());
            }
            account.create("Alice", "long enough".toCharArray());
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().putString("protected_hash", "bad").commit();
            try {
                account.verify("Alice", "long enough".toCharArray());
                fail("Corrupt account data must not authenticate");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("invalid"));
            }
        } finally {
            context.deleteSharedPreferences(name);
        }
    }

    @Test public void legacyVerifierMigratesWithoutChangingCredentials() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "auth-test-" + UUID.randomUUID();
        try {
            SharedPreferences saved = context.getSharedPreferences(name, Context.MODE_PRIVATE);
            byte[] salt = new byte[16];
            String algorithm = Build.VERSION.SDK_INT >= 26 ? "PBKDF2WithHmacSHA256" : "PBKDF2WithHmacSHA1";
            char[] password = "correct password".toCharArray();
            PBEKeySpec spec = new PBEKeySpec(password, salt, 310000, 256);
            byte[] hash = SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded();
            spec.clearPassword();
            assertTrue(saved.edit().putString("username", "Alice")
                    .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                    .putString("algorithm", algorithm).putInt("iterations", 310000).commit());
            LocalAccount account = new LocalAccount(context, name);
            assertTrue(account.verify("Alice", password));
            assertTrue(account.needsProtectionUpgrade());
            account.protectLegacyVerifier();
            assertFalse(saved.contains("hash"));
            assertFalse(account.needsProtectionUpgrade());
            assertTrue(account.verify("Alice", password));
            assertFalse(account.verify("Alice", "wrong password".toCharArray()));
        } finally {
            context.deleteSharedPreferences(name);
        }
    }

    @Test public void credentialChangesRequireCurrentPasswordAndPreserveUnchangedPassword() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "auth-test-" + UUID.randomUUID();
        try {
            LocalAccount account = new LocalAccount(context, name);
            account.create("Alice", "original password".toCharArray());
            assertFalse(account.changeCredentials("wrong".toCharArray(), "Bob", "new password".toCharArray()));
            assertTrue(account.verify("Alice", "original password".toCharArray()));
            try {
                account.changeCredentials("original password".toCharArray(), "Bob", "short".toCharArray());
                fail("Short passwords must be rejected");
            } catch (IllegalArgumentException expected) {
                assertTrue(account.verify("Alice", "original password".toCharArray()));
            }
            assertTrue(account.changeCredentials("original password".toCharArray(), "Bob", new char[0]));
            assertTrue(account.verify("Bob", "original password".toCharArray()));
            assertTrue(account.changeCredentials("original password".toCharArray(), "Bob", "new password".toCharArray()));
            assertFalse(account.verify("Bob", "original password".toCharArray()));
            assertTrue(account.verify("Bob", "new password".toCharArray()));
        } finally {
            context.deleteSharedPreferences(name);
        }
    }

    @Test public void lockoutEscalatesAndPersistentSessionCanBeRevoked() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "auth-test-" + UUID.randomUUID();
        try {
            LocalAccount account = new LocalAccount(context, name);
            account.create("Alice", "correct password".toCharArray());
            assertEquals("password", account.lockMode());
            assertFalse(account.canResumeSession());
            for (int i = 0; i < 5; i++) account.recordFailedAttempt();
            assertTrue(account.remainingLockoutMillis() > 25000);
            assertTrue(context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().putLong("locked_until", 0).commit());
            account.recordFailedAttempt();
            assertTrue(new LocalAccount(context, name).remainingLockoutMillis() > 55000);
            account.recordSuccess();
            assertEquals(0, account.remainingLockoutMillis());
            account.setLockMode("none");
            assertTrue(new LocalAccount(context, name).canResumeSession());
            account.signOut();
            assertFalse(new LocalAccount(context, name).canResumeSession());
            account.signedIn();
            assertTrue(account.canResumeSession());
            account.setLockMode("password");
            assertFalse(account.canResumeSession());
        } finally {
            LocalAccount.lock();
            context.deleteSharedPreferences(name);
        }
    }

    @Test public void removalRequiresPasswordAndResetsLoginPreferences() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "auth-test-" + UUID.randomUUID();
        try {
            LocalAccount account = new LocalAccount(context, name);
            account.create("Alice", "correct password".toCharArray());
            account.setBiometricEnabled(true);
            account.setLockMode("none");
            account.setBlockScreenshots(false);
            LocalAccount.unlock();
            assertFalse(account.removeWithPassword("wrong password".toCharArray()));
            assertTrue(account.verify("Alice", "correct password".toCharArray()));
            assertTrue(account.canResumeSession());
            assertTrue(account.removeWithPassword("correct password".toCharArray()));
            assertFalse(account.exists());
            assertFalse(account.biometricEnabled());
            assertFalse(account.canResumeSession());
            assertEquals("password", account.lockMode());
            assertTrue(account.blockScreenshots());
            assertFalse(LocalAccount.isUnlocked());
            try {
                account.signedIn();
                fail("A removed account cannot sign in");
            } catch (IllegalStateException expected) {
                assertNotNull(expected.getMessage());
            }
            account.create("Bob", "another password".toCharArray());
            assertFalse(account.verify("Alice", "correct password".toCharArray()));
            assertTrue(account.verify("Bob", "another password".toCharArray()));
        } finally {
            LocalAccount.lock();
            context.deleteSharedPreferences(name);
        }
    }
}
