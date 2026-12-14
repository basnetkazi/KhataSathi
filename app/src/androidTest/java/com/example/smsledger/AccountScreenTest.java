package com.example.smsledger;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.app.UiAutomation;
import android.view.accessibility.AccessibilityNodeInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AccountScreenTest {
    @org.junit.Before public void unlockTestSession() { LocalAccount.unlock(); }
    @org.junit.After public void lockTestSession() { LocalAccount.lock(); }
    @Test public void accountListDistinguishesTransactionInclusionAndSmsImport() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String prefix = "T" + UUID.randomUUID().toString().replace("-", "");
        long[] ids = new long[4];
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                for (int i = 0; i < ids.length; i++) {
                    ids[i] = db.createAccount(prefix + i, "bank", prefix + i);
                }
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 2; j++) {
                        assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("", i * 10 + j + 1,
                                "Your " + prefix + i + " was deposited NPR " + (j + 1)));
                    }
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null &&
                            (entry.accountId == ids[2] || (entry.accountId == ids[1] && entry.timestamp == 11))) {
                        db.setTransactionIncluded(entry.id, false);
                    }
                }
                db.updateAccount(ids[1], prefix + 1, "bank", prefix + 1, false);
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Accounts & wallets");
                    View root = activity.getWindow().getDecorView();
                    View all = accountRow(root, prefix + "0 (Bank)");
                    View mixed = accountRow(root, prefix + "1 (Bank)");
                    View none = accountRow(root, prefix + "2 (Bank)");
                    View empty = accountRow(root, prefix + "3 (Bank)");
                    assertNotNull(findText(all, "Transactions: all use standard calculations (2/2)"));
                    assertNotNull(findText(all, "SMS import: on"));
                    assertNotNull(findText(mixed, "Transactions: some use standard calculations (1/2)"));
                    assertNotNull(findText(mixed, "SMS import: off"));
                    assertNotNull(findText(none, "Transactions: none use standard calculations (0/2)"));
                    assertNotNull(findText(empty, "Transactions: no linked records"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                for (long id : ids) {
                    if (id > 0) {
                        db.getWritableDatabase().delete("transactions", "account_id = ?",
                                new String[]{Long.toString(id)});
                        db.getWritableDatabase().delete("accounts", "id = ?",
                                new String[]{Long.toString(id)});
                    }
                }
            }
        }
    }

    private static View accountRow(View root, String name) {
        View title = findText(root, name);
        assertNotNull(title);
        return (View) title.getParent().getParent();
    }

    @Test public void showsMergedIdentifiersAndSeparatesThemOnRequest() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String prefix = "9" + System.nanoTime();
        String first = prefix + "##56789";
        String second = prefix + "###6789";
        String name = "Merge " + prefix;
        String other = "Other " + prefix;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.createAccount(name, "bank", first);
                db.createAccount(other, "bank", second);
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Accounts & wallets");
                    clickText(activity, name + " (Bank)");
                    clickText(activity, "Merge another account");
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                clickNode(automation, other + " (Bank) - " + second);
                clickNode(automation, "Merge");
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), "Primary: " + first));
                    clickText(activity, "Separate " + second);
                });
                clickNode(automation, "Separate");
                scenario.onActivity(activity ->
                        assertNull(findText(activity.getWindow().getDecorView(), "Separate " + second)));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    boolean firstFound = false, secondFound = false;
                    for (LedgerDatabase.Account account : db.accounts()) {
                        if (first.equals(account.identifier)) {
                            firstFound = true;
                            assertEquals(1, account.identifiers.size());
                        }
                        if (second.equals(account.identifier)) secondFound = true;
                    }
                    assertTrue(firstFound && secondFound);
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("accounts", "sms_identifier = ? OR sms_identifier = ?",
                        new String[]{first, second});
            }
        }
    }

    @Test public void accountOpensOnlyItsStatementAndKeepsEditAvailable() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        String name = "Test " + identifier;
        long accountId = -1;
        long transactionId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount(name, "bank", identifier);
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("SenderAlert", System.currentTimeMillis(),
                        "Your " + identifier + " has been deposited by NPR 100\nBank: Example Bank"));
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId) transactionId = entry.id;
                }
                assertTrue(transactionId > 0);
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Accounts & wallets");
                    clickText(activity, name + " - Example Bank - Sender (Bank)");
                    assertNotNull(findText(activity.getWindow().getDecorView(), "Save account settings"));
                    assertNotNull(findText(activity.getWindow().getDecorView(),
                            "SMS senders: SenderAlert. Sender names are not verified."));
                    assertNull(findText(activity.getWindow().getDecorView(), name + "  |  Uncategorized"));
                    EditText draftName = findEditText(activity.getWindow().getDecorView(), "For example, Savings or eSewa");
                    assertNotNull(draftName);
                    draftName.setText("Unsaved draft");
                    clickText(activity, "Transactions (1) - Show");
                    assertNotNull(findText(activity.getWindow().getDecorView(), name + "  |  Uncategorized"));
                    assertEquals("Unsaved draft", findEditText(activity.getWindow().getDecorView(),
                            "For example, Savings or eSewa").getText().toString());
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), "Transactions (1) - Hide"));
                    assertEquals("Unsaved draft", findEditText(activity.getWindow().getDecorView(),
                            "For example, Savings or eSewa").getText().toString());
                });
                scenario.onActivity(activity -> {
                    View accountText = findText(activity.getWindow().getDecorView(), name + "  |  Uncategorized");
                    assertNotNull(accountText);
                    View row = (View) accountText.getParent().getParent();
                    CheckBox checkbox = findCheckBox(row);
                    assertNotNull(checkbox);
                    assertTrue(checkbox.isChecked());
                    checkbox.performClick();
                });
                final long targetId = transactionId;
                scenario.onActivity(activity -> {
                    try (LedgerDatabase db = new LedgerDatabase(context)) {
                        boolean found = false;
                        for (LedgerDatabase.Entry entry : db.entries()) {
                            if (entry.id == targetId) {
                                found = true;
                                assertFalse(entry.included);
                            }
                        }
                        assertTrue(found);
                    }
                    View includeAll = findText(activity.getWindow().getDecorView(),
                            "Use standard calculations for all (0/1)");
                    assertTrue(includeAll instanceof CheckBox);
                    includeAll.performClick();
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                clickNode(automation, "Apply");
                scenario.onActivity(activity -> {
                    try (LedgerDatabase db = new LedgerDatabase(context)) {
                        boolean found = false;
                        for (LedgerDatabase.Entry entry : db.entries()) {
                            if (entry.id == targetId) {
                                found = true;
                                assertTrue(entry.included);
                            }
                        }
                        assertTrue(found);
                    }
                    assertEquals("Unsaved draft", findEditText(activity.getWindow().getDecorView(),
                            "For example, Savings or eSewa").getText().toString());
                    clickText(activity, "Save account settings");
                });
                final long targetAccountId = accountId;
                scenario.onActivity(activity -> {
                    try (LedgerDatabase db = new LedgerDatabase(context)) {
                        boolean found = false;
                        for (LedgerDatabase.Account account : db.accounts()) {
                            if (account.id == targetAccountId) {
                                found = true;
                                assertEquals("Unsaved draft", account.name);
                                assertTrue(account.importEnabled);
                            }
                        }
                        assertTrue(found);
                    }
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (transactionId > 0) db.getWritableDatabase().delete("transactions", "id = ? AND account_id = ?",
                            new String[]{Long.toString(transactionId), Long.toString(accountId)});
                if (accountId > 0) db.getWritableDatabase().delete("accounts",
                            "id = ? AND NOT EXISTS (SELECT 1 FROM transactions WHERE account_id = ?)",
                            new String[]{Long.toString(accountId), Long.toString(accountId)});
            }
        }
    }

    @Test public void deletingWalletRequiresConfirmationAndRemovesOnlyLinkedTransactions() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String walletName = "Wallet " + token;
        long walletId = -1;
        long otherId = -1;
        long loanId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                walletId = db.createAccount(walletName, "wallet", token + "1");
                otherId = db.createAccount("Other " + token, "bank", token + "2");
                loanId = db.createLoan("Person " + token, true);
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("", 1, "Your " + token + "1 was withdrawn NPR 25"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("", 2, "Your " + token + "2 was deposited NPR 10"));
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == walletId) {
                        db.update(entry.id, walletId, entry.category, false, true, entry.paisa, true, loanId, "NPR");
                    }
                }
            }
            final long targetWallet = walletId, targetOther = otherId, targetLoan = loanId;
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Accounts & wallets");
                    clickText(activity, walletName + " (Wallet)");
                    clickText(activity, "Delete account and its transactions");
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                clickNode(automation, "Cancel");
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertTrue(db.accounts().stream().anyMatch(account -> account.id == targetWallet));
                    assertTrue(db.entries().stream().anyMatch(entry ->
                            entry.accountId != null && entry.accountId == targetWallet));
                }
                scenario.onActivity(activity -> clickText(activity, "Delete account and its transactions"));
                clickNode(automation, "Delete account");
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), "Add account or wallet"));
                    try (LedgerDatabase db = new LedgerDatabase(context)) {
                        assertFalse(db.accounts().stream().anyMatch(account -> account.id == targetWallet));
                        assertFalse(db.entries().stream().anyMatch(entry ->
                                entry.accountId != null && entry.accountId == targetWallet));
                        assertTrue(db.entries().stream().anyMatch(entry ->
                                entry.accountId != null && entry.accountId == targetOther));
                        assertTrue(db.loans().stream().anyMatch(loan -> loan.id == targetLoan));
                    }
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                for (long id : new long[]{walletId, otherId}) {
                    if (id > 0) {
                        db.getWritableDatabase().delete("transactions", "account_id = ?",
                                new String[]{Long.toString(id)});
                        db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(id)});
                    }
                }
                if (loanId > 0) db.getWritableDatabase().delete("loan_accounts", "id = ?",
                        new String[]{Long.toString(loanId)});
            }
        }
    }

    private static EditText findEditText(View view, String hint) {
        if (view instanceof EditText && hint.contentEquals(((EditText) view).getHint())) return (EditText) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText result = findEditText(group.getChildAt(i), hint);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static CheckBox findCheckBox(View view) {
        if (view instanceof CheckBox) return (CheckBox) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                CheckBox result = findCheckBox(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void clickNode(UiAutomation automation, String text) {
        try {
            automation.waitForIdle(200, 5000);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new AssertionError(e);
        }
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        assertNotNull(root);
        for (AccessibilityNodeInfo match : root.findAccessibilityNodeInfosByText(text)) {
            if (!text.equalsIgnoreCase(match.getText() == null ? "" : match.getText().toString())) continue;
            Rect bounds = new Rect();
            match.getBoundsInScreen(bounds);
            while (match != null && !match.isClickable()) match = match.getParent();
            if (match != null) {
                assertTrue(match.performAction(AccessibilityNodeInfo.ACTION_CLICK));
            } else {
                long now = SystemClock.uptimeMillis();
                assertTrue(automation.injectInputEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN,
                        bounds.centerX(), bounds.centerY(), 0), true));
                assertTrue(automation.injectInputEvent(MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP,
                        bounds.centerX(), bounds.centerY(), 0), true));
            }
            return;
        }
        fail("Could not find " + text);
    }

    private static void clickDescription(Activity activity, String description) {
        View view = find(activity.getWindow().getDecorView(), description, true);
        assertNotNull(view);
        assertTrue(view.performClick());
    }

    private static void clickText(Activity activity, String text) {
        View view = findText(activity.getWindow().getDecorView(), text);
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static View findText(View view, String text) { return find(view, text, false); }

    private static View find(View view, String value, boolean description) {
        if (description && value.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (!description && view instanceof TextView && value.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), value, description);
                if (match != null) return match;
            }
        }
        return null;
    }
}
