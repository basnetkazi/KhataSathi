package com.example.smsledger;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public class AccessScreenTest {
    private Context context;
    private String oldTheme;
    private boolean hadTheme;
    private boolean initialized;

    @Before public void setup() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeTrue(context.getSharedPreferences("local_account", Context.MODE_PRIVATE).getAll().isEmpty());
        SharedPreferences appearance = context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
        hadTheme = appearance.contains("theme");
        oldTheme = AppTheme.mode(context);
        initialized = true;
        AppTheme.setMode(context, "light");
        LocalAccount.lock();
    }

    @After public void cleanup() {
        if (!initialized) return;
        LocalAccount.lock();
        SharedPreferences account = context.getSharedPreferences("local_account", Context.MODE_PRIVATE);
        if ("TestUser".equals(account.getString("username", ""))) {
            context.deleteSharedPreferences("local_account");
        }
        if (hadTheme) AppTheme.setMode(context, oldTheme);
        else context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().remove("theme").commit();
    }

    @Test public void setupCreatesAccountAndOpensLedger() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
        Activity main = null;
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(activity -> {
                View content = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
                assertEquals(activity.getColor(R.color.light_background),
                        ((android.graphics.drawable.ColorDrawable) content.getBackground()).getColor());
                View root = activity.getWindow().getDecorView();
                TextView subtitle = (TextView) find(root, "Set up your private, local account.", false);
                int cardColor = ((android.graphics.drawable.GradientDrawable)
                        ((View) subtitle.getParent()).getBackground()).getColor().getDefaultColor();
                assertTrue(contrast(subtitle.getCurrentTextColor(), cardColor) >= 4.5);
                ((EditText) find(root, "Username", true)).setText("TestUser");
                ((EditText) find(root, "Password", true)).setText("correct password");
                ((EditText) find(root, "Confirm password", true)).setText("incorrect");
                assertTrue(find(root, "Create account", false).performClick());
                assertNotNull(find(root, "Passwords do not match.", false));
                ((EditText) find(root, "Confirm password", true)).setText("correct password");
                assertTrue(find(root, "Create account", false).performClick());
            });
            main = instrumentation.waitForMonitorWithTimeout(monitor, 20000);
            assertNotNull(main);
            assertTrue(new LocalAccount(context).verify("TestUser", "correct password".toCharArray()));
            assertTrue(LocalAccount.isUnlocked());
        } finally {
            instrumentation.removeMonitor(monitor);
            if (main != null) {
                Activity finished = main;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void removingLoginRequiresPasswordAndKeepsLedgerForNewAccount() {
        String marker = "login-removal-" + java.util.UUID.randomUUID();
        long entryId = -1;
        try {
            try (LedgerDatabase database = new LedgerDatabase(context)) {
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        database.insert("test", System.currentTimeMillis(), "Deposit NPR 100\nremark: " + marker));
                for (LedgerDatabase.Entry entry : database.entries()) {
                    if (entry.remark.equals(marker)) entryId = entry.id;
                }
                assertTrue(entryId > 0);
            }
            LocalAccount account = new LocalAccount(context);
            account.create("TestUser", "correct password".toCharArray());
            account.setBiometricEnabled(true);
            account.setLockMode("none");
            LocalAccount.unlock();
            Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
            Instrumentation.ActivityMonitor loginMonitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
            Instrumentation.ActivityMonitor mainMonitor = null;
            Activity login = null;
            Activity newMain = null;
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    click(find(root, "Settings", true));
                    click(find(root, "Security, collapsed", true));
                    click(find(root, "Login & security", false));
                    click(find(root, "Remove local login account", false));
                });
                setActiveInput(instrumentation, "Current password", "wrong password");
                clickNode(node(instrumentation, "REMOVE LOGIN"));
                assertNotNull(node(instrumentation, "Current password is incorrect."));
                assertTrue(account.verify("TestUser", "correct password".toCharArray()));
                assertTrue(account.canResumeSession());
                setActiveInput(instrumentation, "Current password", "correct password");
                clickNode(node(instrumentation, "REMOVE LOGIN"));
                login = instrumentation.waitForMonitorWithTimeout(loginMonitor, 20000);
                assertNotNull(login);
                assertFalse(account.exists());
                assertFalse(account.canResumeSession());
                assertFalse(account.biometricEnabled());
                Activity setup = login;
                mainMonitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
                instrumentation.runOnMainSync(() -> {
                    View root = setup.getWindow().getDecorView();
                    ((EditText) find(root, "Username", true)).setText("TestUser");
                    ((EditText) find(root, "Password", true)).setText("new password");
                    ((EditText) find(root, "Confirm password", true)).setText("new password");
                    click(find(root, "Create account", false));
                });
                newMain = instrumentation.waitForMonitorWithTimeout(mainMonitor, 20000);
                assertNotNull(newMain);
                assertTrue(account.verify("TestUser", "new password".toCharArray()));
                try (LedgerDatabase database = new LedgerDatabase(context)) {
                    assertTrue(database.entries().stream().anyMatch(entry -> entry.remark.equals(marker)));
                }
            } finally {
                instrumentation.removeMonitor(loginMonitor);
                if (mainMonitor != null) instrumentation.removeMonitor(mainMonitor);
                if (login != null) {
                    Activity finished = login;
                    instrumentation.runOnMainSync(finished::finish);
                }
                if (newMain != null) {
                    Activity finished = newMain;
                    instrumentation.runOnMainSync(finished::finish);
                }
            }
        } finally {
            if (entryId > 0) {
                try (LedgerDatabase database = new LedgerDatabase(context)) {
                    database.getWritableDatabase().delete("transactions", "id = ?",
                            new String[]{Long.toString(entryId)});
                }
            }
        }
    }

    @Test public void fullResetReturnsToSetupAndRemovesAccount() {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("isolatedResetTest")));
        try (LedgerDatabase database = new LedgerDatabase(context)) {
            assertTrue("Reset test requires a fresh isolated emulator", database.entries().isEmpty());
            assertTrue(database.accounts().isEmpty());
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("test", System.currentTimeMillis(), "Deposit NPR 100"));
        }
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        account.setLockMode("none");
        account.setBiometricEnabled(true);
        AppTheme.setMode(context, "dark");
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Activity login = null;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Danger zone, collapsed", true));
                click(find(root, "Reset app", false));
            });
            clickNode(node(instrumentation, "RESET APP"));
            login = instrumentation.waitForMonitorWithTimeout(monitor, 20000);
            assertNotNull(login);
            assertFalse(account.exists());
            assertFalse(account.biometricEnabled());
            assertFalse(account.canResumeSession());
            assertEquals("system", AppTheme.mode(context));
            try (LedgerDatabase database = new LedgerDatabase(context)) {
                assertTrue(database.entries().isEmpty());
            }
            Activity setup = login;
            instrumentation.runOnMainSync(() ->
                    assertNotNull(find(setup.getWindow().getDecorView(), "Create account", false)));
        } finally {
            instrumentation.removeMonitor(monitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void appLocksOnBackgroundAndDirectEntryRequiresLogin() {
        new LocalAccount(context).create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Instrumentation.ActivityMonitor mainMonitor = null;
        Activity login = null;
        Activity reopened = null;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.moveToState(Lifecycle.State.CREATED);
            assertFalse(LocalAccount.isUnlocked());
            android.content.Intent direct = new android.content.Intent(context, MainActivity.class);
            direct.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(direct);
            login = instrumentation.waitForMonitorWithTimeout(monitor, 10000);
            assertNotNull("Direct entry must require login", login);
            assertFalse(LocalAccount.isUnlocked());
            Activity loginScreen = login;
            instrumentation.runOnMainSync(() -> {
                View root = loginScreen.getWindow().getDecorView();
                ((EditText) find(root, "Username", true)).setText("TestUser");
                ((EditText) find(root, "Password", true)).setText("incorrect password");
                assertTrue(find(root, "Sign in", false).performClick());
            });
            waitForText(instrumentation, loginScreen, "Incorrect username or password.");
            assertFalse(LocalAccount.isUnlocked());
            mainMonitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
            instrumentation.runOnMainSync(() -> {
                View root = loginScreen.getWindow().getDecorView();
                ((EditText) find(root, "Password", true)).setText("correct password");
                assertTrue(find(root, "Sign in", false).performClick());
            });
            reopened = instrumentation.waitForMonitorWithTimeout(mainMonitor, 20000);
            assertNotNull(reopened);
            assertTrue(LocalAccount.isUnlocked());
        } finally {
            instrumentation.removeMonitor(monitor);
            if (mainMonitor != null) instrumentation.removeMonitor(mainMonitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
            if (reopened != null) {
                Activity finished = reopened;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void themeSettingAndAboutAreAvailableAfterLogin() {
        AppTheme.setMode(context, "system");
        assertEquals((context.getResources().getConfiguration().uiMode &
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES, AppTheme.dark(context));
        AppTheme.setMode(context, "light");
        new LocalAccount(context).create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View content = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
                assertEquals(activity.getColor(R.color.light_background),
                        ((android.graphics.drawable.ColorDrawable) content.getBackground()).getColor());
                View root = activity.getWindow().getDecorView();
                TextView netDetail = (TextView) find(root, "Income minus expenses", false);
                int netColor = ((android.graphics.drawable.GradientDrawable)
                        ((View) netDetail.getParent()).getBackground()).getColor().getDefaultColor();
                assertTrue(contrast(netDetail.getCurrentTextColor(), netColor) >= 4.5);
                assertTrue(find(root, "Settings", true).performClick());
                View group = (View) find(root, "SMS import, expanded", true).getParent();
                int surface = ((android.graphics.drawable.GradientDrawable) group.getBackground())
                        .getColor().getDefaultColor();
                assertEquals(activity.getColor(R.color.light_surface), surface);
                assertTrue(luminance(surface) < luminance(activity.getColor(R.color.light_background)) - 0.05);
                TextView groupTitle = (TextView) find(group, "SMS import", false);
                assertTrue(contrast(groupTitle.getCurrentTextColor(), surface) >= 4.5);
                assertNotNull(find(root, "Contact developer: arunkr.basnet@gmail.com", false));
                click(find(root, "Theme: Light", false));
            });
            Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
            AccessibilityNodeInfo choice = node(instrumentation, "Dark");
            android.graphics.Rect bounds = new android.graphics.Rect();
            choice.getBoundsInScreen(bounds);
            assertFalse(bounds.isEmpty());
            long now = android.os.SystemClock.uptimeMillis();
            instrumentation.sendPointerSync(android.view.MotionEvent.obtain(
                    now, now, android.view.MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0));
            instrumentation.sendPointerSync(android.view.MotionEvent.obtain(
                    now, now + 50, android.view.MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0));
            for (int i = 0; i < 100 && !AppTheme.mode(context).equals("dark"); i++) {
                android.os.SystemClock.sleep(50);
            }
            assertEquals("dark", AppTheme.mode(context));
            instrumentation.waitForIdleSync();
            scenario.onActivity(activity -> {
                assertTrue(AppTheme.dark(activity));
                View content = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
                assertEquals(0xff111c20, ((android.graphics.drawable.ColorDrawable) content.getBackground()).getColor());
                View screen = activity.getWindow().getDecorView();
                assertNotNull(find(screen, "Theme: Dark", false));
                click(find(screen, "About, collapsed", true));
                click(find(screen, "About KhataSathi", false));
            });
            assertNotNull(node(instrumentation, "About KhataSathi"));
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull(find(root, "KhataSathi logo", true));
                assertNotNull(find(root, "A clearer picture of your money", false));
                assertNotNull(find(root, context.getString(R.string.copyright_notice), false));
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull(find(root, "A clearer picture of your money", false));
                click(find(root, "Back to settings", false));
                assertNotNull(find(root, "About KhataSathi", false));
            });
        }
    }

    @Test public void biometricLoginShowsAccessibleFingerprintIcon() {
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        account.setBiometricEnabled(true);
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                View fingerprint = find(root, "Use fingerprint", true);
                assertTrue(fingerprint instanceof android.widget.ImageButton);
                assertNotNull(((android.widget.ImageButton) fingerprint).getDrawable());
                assertNotNull(find(root, "Username", true));
                assertNotNull(find(root, "Password", true));
                if (!BiometricUnlock.available(context)) {
                    click(fingerprint);
                    assertNotNull(find(root, "Strong biometrics are unavailable. Use your password instead.", false));
                }
            });
        }
    }

    @Test public void returningFromFilePickerKeepsSettingsAccessible() {
        new LocalAccount(context).create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor loginMonitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Activity login = null;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Spreadsheets, collapsed", true));
                click(find(root, "Export transactions as CSV", false));
            });
            instrumentation.waitForIdleSync();
            boolean stopped = !LocalAccount.isUnlocked();
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            if (stopped) {
                login = instrumentation.waitForMonitorWithTimeout(loginMonitor, 20000);
                assertNotNull("Returning to a stopped ledger should require login", login);
                Activity loginScreen = login;
                instrumentation.runOnMainSync(() -> {
                    View root = loginScreen.getWindow().getDecorView();
                    ((EditText) find(root, "Username", true)).setText("TestUser");
                    ((EditText) find(root, "Password", true)).setText("correct password");
                    click(find(root, "Sign in", false));
                });
                for (int i = 0; i < 200 && !LocalAccount.isUnlocked(); i++) android.os.SystemClock.sleep(100);
                assertTrue(LocalAccount.isUnlocked());
            }
            instrumentation.waitForIdleSync();
            scenario.onActivity(activity ->
                    assertNotNull(find(activity.getWindow().getDecorView(), "Export transactions as CSV", false)));
        } finally {
            instrumentation.removeMonitor(loginMonitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void unavailableBiometricsDoNotDisablePasswordLogin() {
        assumeTrue(!BiometricUnlock.available(context));
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Security, collapsed", true));
                click(find(root, "Login & security", false));
                click(find(root, "Log in with biometrics", false));
                assertFalse(account.biometricEnabled());
                assertTrue(account.verify("TestUser", "correct password".toCharArray()));
            });
        }
    }

    @Test public void privacyAndManualLockApplyImmediately() {
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Activity login = null;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Security, collapsed", true));
                click(find(root, "Login & security", false));
                assertTrue((activity.getWindow().getAttributes().flags &
                        android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0);
                ((android.widget.Switch) find(root, "Block screenshots & hide in recent apps", false)).setChecked(false);
                assertFalse(account.blockScreenshots());
                assertEquals(0, activity.getWindow().getAttributes().flags &
                        android.view.WindowManager.LayoutParams.FLAG_SECURE);
                ((android.widget.RadioButton) find(root, "Don't lock KhataSathi", false)).setChecked(true);
            });
            AccessibilityNodeInfo choice = node(instrumentation, "CONTINUE");
            android.graphics.Rect bounds = new android.graphics.Rect();
            choice.getBoundsInScreen(bounds);
            long now = android.os.SystemClock.uptimeMillis();
            instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now,
                    android.view.MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0));
            instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now + 50,
                    android.view.MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0));
            instrumentation.waitForIdleSync();
            assertTrue(account.canResumeSession());
            scenario.onActivity(activity -> click(find(activity.getWindow().getDecorView(), "Lock now", false)));
            login = instrumentation.waitForMonitorWithTimeout(monitor, 10000);
            assertNotNull(login);
            assertFalse(account.canResumeSession());
            assertFalse(LocalAccount.isUnlocked());
            Activity screen = login;
            instrumentation.runOnMainSync(() -> assertEquals(0, screen.getWindow().getAttributes().flags &
                    android.view.WindowManager.LayoutParams.FLAG_SECURE));
        } finally {
            instrumentation.removeMonitor(monitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void returningToStoppedLedgerRequiresReauthentication() {
        new LocalAccount(context).create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(LoginActivity.class.getName(), null, false);
        Activity login = null;
        Activity main = null;
        try {
            android.content.Intent intent = new android.content.Intent(context, MainActivity.class);
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            main = instrumentation.startActivitySync(intent);
            Activity ledger = main;
            instrumentation.runOnMainSync(() -> assertTrue(ledger.moveTaskToBack(true)));
            for (int i = 0; i < 100 && LocalAccount.isUnlocked(); i++) android.os.SystemClock.sleep(50);
            assertFalse(LocalAccount.isUnlocked());
            android.app.ActivityManager manager = context.getSystemService(android.app.ActivityManager.class);
            boolean restored = false;
            for (android.app.ActivityManager.AppTask task : manager.getAppTasks()) {
                if (task.getTaskInfo().id == main.getTaskId()) {
                    task.moveToFront();
                    restored = true;
                    break;
                }
            }
            assertTrue(restored);
            login = instrumentation.waitForMonitorWithTimeout(monitor, 10000);
            assertNotNull(login);
            assertTrue(login.getIntent().getBooleanExtra("reauth", false));
            Activity loginScreen = login;
            instrumentation.runOnMainSync(() -> {
                View root = loginScreen.getWindow().getDecorView();
                ((EditText) find(root, "Username", true)).setText("TestUser");
                ((EditText) find(root, "Password", true)).setText("correct password");
                click(find(root, "Sign in", false));
            });
            for (int i = 0; i < 200 && !LocalAccount.isUnlocked(); i++) android.os.SystemClock.sleep(100);
            assertTrue(LocalAccount.isUnlocked());
        } finally {
            instrumentation.removeMonitor(monitor);
            if (login != null) {
                Activity finished = login;
                instrumentation.runOnMainSync(finished::finish);
            }
            if (main != null) {
                Activity finished = main;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void missingPhoneLockFallsBackToPassword() {
        assumeTrue(!PhoneScreenUnlock.available(context));
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        account.setLockMode("device");
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
        Activity main = null;
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull(find(root, "Set a phone screen lock first, or use your KhataSathi password.", false));
                ((EditText) find(root, "Username", true)).setText("TestUser");
                ((EditText) find(root, "Password", true)).setText("correct password");
                click(find(root, "Sign in", false));
            });
            main = instrumentation.waitForMonitorWithTimeout(monitor, 20000);
            assertNotNull(main);
            assertTrue(LocalAccount.isUnlocked());
        } finally {
            instrumentation.removeMonitor(monitor);
            if (main != null) {
                Activity finished = main;
                instrumentation.runOnMainSync(finished::finish);
            }
        }
    }

    @Test public void credentialFormChecksConfirmationAndCurrentPassword() {
        LocalAccount account = new LocalAccount(context);
        account.create("TestUser", "correct password".toCharArray());
        LocalAccount.unlock();
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                click(find(root, "Settings", true));
                click(find(root, "Security, collapsed", true));
                click(find(root, "Login & security", false));
                ((EditText) find(root, "Current password", true)).setText("incorrect password");
                ((EditText) find(root, "New password (optional, at least 8 characters)", true)).setText("new password");
                ((EditText) find(root, "Confirm new password", true)).setText("different password");
                click(find(root, "Update login", false));
                assertNotNull(find(root, "New passwords do not match.", false));
                ((EditText) find(root, "Confirm new password", true)).setText("new password");
                click(find(root, "Update login", false));
            });
            final Activity[] screen = new Activity[1];
            scenario.onActivity(activity -> screen[0] = activity);
            waitForText(instrumentation, screen[0], "Current password is incorrect.");
            assertTrue(account.verify("TestUser", "correct password".toCharArray()));
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                ((EditText) find(root, "Current password", true)).setText("correct password");
                ((EditText) find(root, "New password (optional, at least 8 characters)", true)).setText("new password");
                ((EditText) find(root, "Confirm new password", true)).setText("new password");
                click(find(root, "Update login", false));
            });
            for (int i = 0; i < 200 && !account.verify("TestUser", "new password".toCharArray()); i++) {
                android.os.SystemClock.sleep(100);
            }
            assertTrue(account.verify("TestUser", "new password".toCharArray()));
        }
    }

    private static AccessibilityNodeInfo node(Instrumentation instrumentation, String text) {
        for (int i = 0; i < 100; i++) {
            AccessibilityNodeInfo root = instrumentation.getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo result : root.findAccessibilityNodeInfosByText(text)) {
                    if (text.contentEquals(result.getText() == null ? "" : result.getText())) return result;
                }
            }
            android.os.SystemClock.sleep(100);
        }
        fail("Node not shown: " + text);
        return null;
    }

    private static void waitForText(Instrumentation instrumentation, Activity activity, String text) {
        for (int i = 0; i < 200; i++) {
            boolean[] found = {false};
            instrumentation.runOnMainSync(() -> found[0] = find(activity.getWindow().getDecorView(), text, false) != null);
            if (found[0]) return;
            android.os.SystemClock.sleep(100);
        }
        fail("Text not shown: " + text);
    }

    private static void setActiveInput(Instrumentation instrumentation, String description, String value) {
        AccessibilityNodeInfo input = null;
        for (int i = 0; i < 100 && input == null; i++) {
            input = findNode(instrumentation.getUiAutomation().getRootInActiveWindow(), description);
            if (input == null) android.os.SystemClock.sleep(100);
        }
        assertNotNull(input);
        android.os.Bundle arguments = new android.os.Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments));
    }

    private static AccessibilityNodeInfo findNode(AccessibilityNodeInfo node, String description) {
        if (node == null) return null;
        if (description.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo match = findNode(node.getChild(i), description);
            if (match != null) return match;
        }
        return null;
    }

    private static void clickNode(AccessibilityNodeInfo node) {
        assertNotNull(node);
        while (node != null && !node.isClickable()) node = node.getParent();
        assertNotNull(node);
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK));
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

    private static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear(android.graphics.Color.red(color)) +
                0.7152 * linear(android.graphics.Color.green(color)) +
                0.0722 * linear(android.graphics.Color.blue(color));
    }

    private static double linear(int value) {
        double component = value / 255.0;
        return component <= 0.04045 ? component / 12.92 : Math.pow((component + 0.055) / 1.055, 2.4);
    }
}
