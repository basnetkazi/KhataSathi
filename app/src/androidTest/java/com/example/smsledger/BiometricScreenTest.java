package com.example.smsledger;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.KeyStore;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public class BiometricScreenTest {
    @Test public void biometricCanBeEnabledAndUsedForLogin() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        assumeTrue(context.getSharedPreferences("local_account", Context.MODE_PRIVATE).getAll().isEmpty());
        assumeTrue(BiometricUnlock.available(context));
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        assumeTrue(!store.containsAlias("khatasathi_biometric"));
        LocalAccount account = new LocalAccount(context);
        Instrumentation.ActivityMonitor loginMonitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Activity login = null;
        Activity main = null;
        try {
            account.create("BiometricTest", "correct password".toCharArray());
            LocalAccount.unlock();
            android.content.Intent intent = new android.content.Intent(context, MainActivity.class);
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            main = instrumentation.startActivitySync(intent);
            Activity ledger = main;
            instrumentation.runOnMainSync(() -> {
                View root = ledger.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Security, collapsed", true));
                click(find(root, "Login & security", false));
                click(find(root, "Log in with biometrics", false));
            });
            for (int i = 0; i < 400 && !account.biometricEnabled(); i++) android.os.SystemClock.sleep(100);
            assertTrue("Biometric enrollment confirmation did not succeed", account.biometricEnabled());
            instrumentation.runOnMainSync(() -> click(find(ledger.getWindow().getDecorView(), "Lock now", false)));
            login = instrumentation.waitForMonitorWithTimeout(loginMonitor, 10000);
            assertNotNull(login);
            assertFalse(LocalAccount.isUnlocked());
            Activity loginScreen = login;
            instrumentation.runOnMainSync(() ->
                    click(find(loginScreen.getWindow().getDecorView(), "Use fingerprint", true)));
            for (int i = 0; i < 400 && !LocalAccount.isUnlocked(); i++) android.os.SystemClock.sleep(100);
            assertTrue("Biometric sign-in did not succeed", LocalAccount.isUnlocked());
        } finally {
            instrumentation.removeMonitor(loginMonitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
            if (main != null) {
                Activity finished = main;
                instrumentation.runOnMainSync(finished::finish);
            }
            LocalAccount.lock();
            if ("BiometricTest".equals(context.getSharedPreferences("local_account", Context.MODE_PRIVATE)
                    .getString("username", ""))) context.deleteSharedPreferences("local_account");
            store.deleteEntry("khatasathi_biometric");
        }
    }

    private static void click(View view) {
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static View find(View view, String text, boolean description) {
        if (description && text.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) {
            return view;
        }
        if (!description && view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), text, description);
                if (result != null) return result;
            }
        }
        return null;
    }
}
