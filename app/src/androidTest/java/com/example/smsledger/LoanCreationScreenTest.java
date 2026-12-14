package com.example.smsledger;

import android.app.UiAutomation;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.List;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LoanCreationScreenTest {
    @org.junit.Before public void unlockTestSession() { LocalAccount.unlock(); }
    @org.junit.After public void lockTestSession() { LocalAccount.lock(); }
    @Test public void loanAccountNamesAndRoleIconsAreClear() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = UUID.randomUUID().toString().replace("-", "");
        String given = "Given " + token;
        String borrowed = "Borrowed " + token;
        long givenId;
        long borrowedId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            givenId = db.createLoan(given, true);
            borrowedId = db.createLoan(borrowed, false);
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    click(root, "Settings", true);
                    click(root, "Loan accounts", false);
                    View givenName = find(root, given, false);
                    View borrowedName = find(root, borrowed, false);
                    assertNotNull(givenName);
                    assertNotNull(borrowedName);
                    View givenRow = (View) givenName.getParent().getParent();
                    View borrowedRow = (View) borrowedName.getParent().getParent();
                    View givenIcon = find(givenRow, "Money given, receivable", true);
                    View borrowedIcon = find(borrowedRow, "Money borrowed, payable", true);
                    assertNotNull(givenIcon);
                    assertNotNull(borrowedIcon);
                    assertEquals(0xffc7e1d1, ((android.graphics.drawable.GradientDrawable)
                            givenIcon.getBackground()).getColor().getDefaultColor());
                    assertEquals(0xffe8cfca, ((android.graphics.drawable.GradientDrawable)
                            borrowedIcon.getBackground()).getColor().getDefaultColor());
                    assertTrue(((ViewGroup) givenRow).indexOfChild(givenIcon) > 0);
                    assertTrue(((ViewGroup) borrowedRow).indexOfChild(borrowedIcon) > 0);
                    click(root, given, false);
                    assertNotNull(find(root, given, false));
                    assertNotNull(find(root, "Given | Open", false));
                    assertNull(find(root, "Lent to " + given, false));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("loan_accounts", "id IN (?, ?)",
                        new String[]{Long.toString(givenId), Long.toString(borrowedId)});
            }
        }
    }

    @Test public void deletingLoanKeepsTransactionsAndHidesLegacyUsdActivity() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String person = "Delete " + token;
        long accountId;
        long loanId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            accountId = db.createAccount("Test " + token, "bank", token);
            loanId = db.createLoan(person, true);
            long now = System.currentTimeMillis();
            db.insert("test", now, "Your " + token + " was withdrawn NPR 30\nremark: " + token + "npr");
            db.insert("test", now + 1, "Your " + token + " was withdrawn USD 70\nremark: " + token + "usd");
            for (LedgerDatabase.Entry entry : db.entries()) {
                if (entry.accountId == null || entry.accountId != accountId) continue;
                if ("NPR".equals(entry.currency)) {
                    db.update(entry.id, accountId, entry.category, entry.deposit, true, entry.paisa,
                            true, loanId, "NPR");
                } else {
                    android.content.ContentValues legacy = new android.content.ContentValues();
                    legacy.put("loan_id", loanId);
                    db.getWritableDatabase().update("transactions", legacy, "id = ?",
                            new String[]{Long.toString(entry.id)});
                }
            }
            db.saveLoanAdjustment(null, loanId, true, 500, "USD", "Old USD cash");
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    click(root, "Settings", true);
                    click(root, "Loan accounts", false);
                    View name = find(root, person, false);
                    View row = (View) name.getParent().getParent();
                    assertFalse(containsText(row, "USD"));
                    click(root, person, false);
                    assertFalse(containsText(root, "USD"));
                    assertNotNull(find(root, token + "npr", false));
                    assertNull(find(root, token + "usd", false));
                    assertTrue(containsText(root, "non-NPR loan activity is retained"));
                    click(root, "Mark loan settled", false);
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                assertNotNull(node(automation, "Calculated outstanding: NPR 30.00. " +
                        "Marking it settled does not change this amount. " +
                        "Reopen it before changing transactions or adjustments." +
                        " Non-NPR activity is hidden here and will also be locked."));
                clickNode(node(automation, "Cancel"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    click(root, "Delete loan account", false);
                });
                assertNotNull(node(automation, "Delete loan account?"));
                clickNode(node(automation, "Cancel"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertTrue(db.loanAdjustments().stream().anyMatch(adjustment -> adjustment.loanId == loanId));
                }
                scenario.onActivity(activity -> click(activity.getWindow().getDecorView(), "Delete loan account", false));
                clickNode(node(automation, "Delete"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertFalse(db.loanAdjustments().stream().anyMatch(adjustment -> adjustment.loanId == loanId));
                    int count = 0;
                    for (LedgerDatabase.Entry entry : db.entries()) {
                        if (entry.accountId != null && entry.accountId == accountId) {
                            assertNull(entry.loanId);
                            count++;
                        }
                    }
                    assertEquals(2, count);
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "account_id = ?", new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("loan_accounts", "id = ?", new String[]{Long.toString(loanId)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void manualAdjustmentUpdatesLoanButNotDashboardTransactions() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String person = "Manual " + UUID.randomUUID().toString().replace("-", "");
        long loanId;
        java.math.BigInteger incomeBefore;
        java.math.BigInteger expenseBefore;
        int countBefore;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            loanId = db.createLoan(person, true);
            List<LedgerDatabase.Entry> records = db.entries();
            countBefore = records.size();
            incomeBefore = LedgerTotals.forCurrency(records, "NPR").income();
            expenseBefore = LedgerTotals.forCurrency(records, "NPR").expenses();
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    click(root, "Settings", true);
                    click(root, "Loan accounts", false);
                    click(root, person, false);
                    click(root, "Add manual adjustment", false);
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                clickNode(node(automation, "Increase amount owed (loan or opening balance)"));
                setText(nodeDescription(automation, "Adjustment amount"), "200");
                setText(nodeDescription(automation, "Adjustment remark"), "Cash opening");
                clickNode(node(automation, "Save"));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    List<LedgerDatabase.Entry> records = db.entries();
                    assertEquals(countBefore, records.size());
                    assertEquals(incomeBefore, LedgerTotals.forCurrency(records, "NPR").income());
                    assertEquals(expenseBefore, LedgerTotals.forCurrency(records, "NPR").expenses());
                }
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "NPR 200.00", false));
                    click(root, "Increase owed", false);
                });
                clickNode(node(automation, "Decrease amount owed (repayment)"));
                setText(nodeDescription(automation, "Adjustment amount"), "50");
                setText(nodeDescription(automation, "Adjustment remark"), "Cash repaid");
                clickNode(node(automation, "Save"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "NPR -50.00", false));
                    click(root, "Mark loan settled", false);
                });
                assertNotNull(node(automation, "Calculated outstanding: NPR -50.00. " +
                        "Marking it settled does not change this amount. " +
                        "Reopen it before changing transactions or adjustments."));
                clickNode(node(automation, "Cancel"));
                scenario.onActivity(activity -> click(activity.getWindow().getDecorView(), "Decrease owed", false));
                clickNode(node(automation, "Delete"));
                assertNotNull(node(automation, "Delete adjustment?"));
                clickNode(node(automation, "Delete"));
                scenario.onActivity(activity -> assertNotNull(find(activity.getWindow().getDecorView(), "NPR 0.00", false)));
            }
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                assertTrue(db.loanAdjustments().isEmpty());
                List<LedgerDatabase.Entry> records = db.entries();
                assertEquals(countBefore, records.size());
                assertEquals(incomeBefore, LedgerTotals.forCurrency(records, "NPR").income());
                assertEquals(expenseBefore, LedgerTotals.forCurrency(records, "NPR").expenses());
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("loan_accounts", "id = ?", new String[]{Long.toString(loanId)});
            }
        }
    }

    @Test public void createsAndLinksLoanWithoutLosingTransactionEdits() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        String accountName = "Test " + identifier;
        String person = "Person " + identifier;
        long accountId = -1;
        long transactionId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount(accountName, "bank", identifier);
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("SomeBankSMS", System.currentTimeMillis(),
                        "Your " + identifier + " has been withdrawn by NPR 100"));
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId) transactionId = entry.id;
                }
                assertTrue(transactionId > 0);
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    click(activity.getWindow().getDecorView(), "Settings", true);
                    click(activity.getWindow().getDecorView(), "Accounts & wallets", false);
                    click(activity.getWindow().getDecorView(), accountName + " - SomeBank (Bank)", false);
                    click(activity.getWindow().getDecorView(), "Transactions (1) - Show", false);
                    click(activity.getWindow().getDecorView(), accountName + "  |  Uncategorized", false);
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                setText(node(automation, "100.00"), "123.45");
                clickNode(node(automation, "Create loan account"));
                assertNotNull(node(automation, "I lent money to this person"));
                AccessibilityNodeInfo nameField = editable(automation.getRootInActiveWindow());
                assertNotNull(nameField);
                setText(nameField, person);
                clickNode(node(automation, "I lent money to this person"));
                clickNode(node(automation, "Create"));
                assertNotNull(node(automation, "123.45"));
                assertNotNull(node(automation, "Lent to " + person));
                clickNode(node(automation, "Save"));
                automation.waitForIdle(200, 5000);
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    LedgerDatabase.Entry updated = null;
                    for (LedgerDatabase.Entry entry : db.entries()) {
                        if (entry.id == transactionId) updated = entry;
                    }
                    assertNotNull(updated);
                    assertEquals(12345, updated.paisa);
                    assertNotNull(updated.loanId);
                    boolean found = false;
                    for (LedgerDatabase.Loan loan : db.loans()) {
                        if (loan.id == updated.loanId && loan.name.equals(person) && loan.lent) found = true;
                    }
                    assertTrue(found);
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (transactionId > 0) db.getWritableDatabase().delete("transactions", "id = ? AND account_id = ?",
                        new String[]{Long.toString(transactionId), Long.toString(accountId)});
                if (accountId > 0) db.getWritableDatabase().delete("accounts",
                        "id = ? AND NOT EXISTS (SELECT 1 FROM transactions WHERE account_id = ?)",
                        new String[]{Long.toString(accountId), Long.toString(accountId)});
                db.getWritableDatabase().delete("loan_accounts",
                        "name = ? AND NOT EXISTS (SELECT 1 FROM transactions WHERE loan_id = loan_accounts.id)",
                        new String[]{person});
            }
        }
    }

    private static AccessibilityNodeInfo node(UiAutomation automation, String text) throws Exception {
        for (int attempt = 0; attempt < 20; attempt++) {
            automation.waitForIdle(200, 5000);
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null) {
                List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(text);
                for (AccessibilityNodeInfo match : matches) {
                    if (text.equalsIgnoreCase(match.getText() == null ? "" : match.getText().toString())) return match;
                }
            }
            Thread.sleep(100);
        }
        fail("Could not find " + text);
        return null;
    }

    private static void setText(AccessibilityNodeInfo node, String text) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args));
    }

    private static AccessibilityNodeInfo nodeDescription(UiAutomation automation, String description) throws Exception {
        automation.waitForIdle(200, 5000);
        AccessibilityNodeInfo result = findDescription(automation.getRootInActiveWindow(), description);
        assertNotNull(result);
        return result;
    }

    private static AccessibilityNodeInfo findDescription(AccessibilityNodeInfo node, String description) {
        if (node == null) return null;
        if (description.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findDescription(node.getChild(i), description);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo editable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo match = editable(node.getChild(i));
            if (match != null) return match;
        }
        return null;
    }

    private static void clickNode(AccessibilityNodeInfo node) {
        while (node != null && !node.isClickable()) node = node.getParent();
        assertNotNull(node);
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK));
    }

    private static void click(View root, String text, boolean description) {
        View view = find(root, text, description);
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static View find(View view, String text, boolean description) {
        if (description && text.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (!description && view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), text, description);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static boolean containsText(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(text)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }
}
