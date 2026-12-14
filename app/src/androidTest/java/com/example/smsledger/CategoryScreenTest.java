package com.example.smsledger;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CategoryScreenTest {
    @org.junit.Before public void unlockTestSession() { LocalAccount.unlock(); }
    @org.junit.After public void lockTestSession() { LocalAccount.lock(); }
    @Test public void resetRequiresConfirmationAndCancelKeepsAccounts() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        long accountId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            accountId = db.createAccount("Reset test", "bank",
                    "T" + java.util.UUID.randomUUID().toString().replace("-", ""));
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickDescription(activity, "Danger zone, collapsed");
                    clickText(activity, "Reset app");
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                automation.waitForIdle(100, 5000);
                AccessibilityNodeInfo root = automation.getRootInActiveWindow();
                assertNotNull(root);
                assertFalse(root.findAccessibilityNodeInfosByText("Reset the app?").isEmpty());
                assertFalse(root.findAccessibilityNodeInfosByText("including settled loans").isEmpty());
                java.util.List<AccessibilityNodeInfo> cancel = root.findAccessibilityNodeInfosByText("Cancel");
                assertFalse(cancel.isEmpty());
                assertTrue(cancel.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK));
            }
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                assertTrue(db.accounts().stream().anyMatch(account -> account.id == accountId));
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("accounts", "id = ?",
                        new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void categoryTabsSwitchAndSurviveRecreation() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                clickDescription(activity, "Settings");
                clickText(activity, "Income & expense categories");
                assertNotNull(findText(activity.getWindow().getDecorView(), "Add income category"));
                assertNull(findText(activity.getWindow().getDecorView(), "Add expense category"));
                clickText(activity, "Expenses");
                assertNotNull(findText(activity.getWindow().getDecorView(), "Add expense category"));
                assertNull(findText(activity.getWindow().getDecorView(), "Add income category"));
                assertNotNull(findDescription(activity.getWindow().getDecorView(), "Expense categories, selected"));
                android.graphics.drawable.RippleDrawable ripple = (android.graphics.drawable.RippleDrawable)
                        findText(activity.getWindow().getDecorView(), "Add expense category").getBackground();
                android.graphics.drawable.GradientDrawable background =
                        (android.graphics.drawable.GradientDrawable) ripple.getDrawable(0);
                assertEquals(0xff993c34, background.getColor().getDefaultColor());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertNotNull(findText(activity.getWindow().getDecorView(), "Add expense category"));
                assertNotNull(findDescription(activity.getWindow().getDecorView(), "Expense categories, selected"));
                clickText(activity, "Income");
                assertNotNull(findText(activity.getWindow().getDecorView(), "Add income category"));
            });
        }
    }

    @Test public void newCategoryCanSelectAColor() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String category = "Color " + java.util.UUID.randomUUID().toString().replace("-", "");
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Income & expense categories");
                    clickText(activity, "Expenses");
                    clickText(activity, "Add expense category");
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                automation.waitForIdle(100, 5000);
                AccessibilityNodeInfo root = automation.getRootInActiveWindow();
                AccessibilityNodeInfo input = findNodeClass(root, "android.widget.EditText");
                assertNotNull(input);
                android.os.Bundle value = new android.os.Bundle();
                value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, category);
                assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value));
                AccessibilityNodeInfo spinner = findNodeDescription(automation.getRootInActiveWindow(), "Category color");
                assertNotNull(spinner);
                assertTrue(spinner.performAction(AccessibilityNodeInfo.ACTION_CLICK));
                clickNode(automation, "Pink");
                clickNode(automation, "Save");
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertEquals(CategoryColors.VALUES[8], db.categoryColors(false).get(category));
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("categories", "name = ? AND deposit = 0", new String[]{category});
            }
        }
    }

    private static AccessibilityNodeInfo findNodeClass(AccessibilityNodeInfo node, String type) {
        if (node == null) return null;
        if (type.contentEquals(node.getClassName() == null ? "" : node.getClassName())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeClass(node.getChild(i), type);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findNodeDescription(AccessibilityNodeInfo node, String description) {
        if (node == null) return null;
        if (description.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeDescription(node.getChild(i), description);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void categoryColorHighlightsTransactionsAndLoanUsesItsOwnIcon() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + java.util.UUID.randomUUID().toString().replace("-", "");
        String category = "Color " + token;
        long now = System.currentTimeMillis();
        long accountId = -1;
        long loanId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + token, "bank", token);
                loanId = db.createLoan("Test " + token, true);
                db.addCategory(category, true);
                db.insert("test", now, "Your " + token + " was deposited NPR 20\nremark: " + token + "loan");
                db.insert("test", now - 1, "Your " + token + " was deposited NPR 10\nremark: " + token + "normal");
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId) {
                        db.update(entry.id, entry.accountId, category, true, true, entry.paisa, true,
                                entry.remark.equals(token + "loan") ? loanId : null, "NPR");
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Settings");
                    clickText(activity, "Income & expense categories");
                    clickText(activity, category);
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                clickNode(automation, "Change color");
                clickNode(automation, "Blue");
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertEquals(CategoryColors.VALUES[6], db.categoryColors(true).get(category));
                }
                scenario.onActivity(activity -> {
                    clickDescription(activity, "Transactions");
                    View root = activity.getWindow().getDecorView();
                    View loanRemark = findText(root, token + "loan");
                    View normalRemark = findText(root, token + "normal");
                    assertNotNull(loanRemark);
                    assertNotNull(normalRemark);
                    View loanCard = (View) loanRemark.getParent().getParent().getParent();
                    View normalCard = (View) normalRemark.getParent().getParent().getParent();
                    View account = findText(loanCard, "Test " + token);
                    View time = findText(loanCard, " | " +
                            java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(now)));
                    assertNotNull(account);
                    assertNotNull(time);
                    assertSame(account.getParent(), time.getParent());
                    assertNotNull(findText(loanCard, category));
                    assertNotNull(findDescription(loanCard, "Loan transaction"));
                    assertNull(findDescription(loanCard, "Deposit, arrow up"));
                    assertNotNull(findDescription(normalCard, "Deposit, arrow up"));
                    android.graphics.drawable.RippleDrawable ripple =
                            (android.graphics.drawable.RippleDrawable) loanCard.getBackground();
                    android.graphics.drawable.GradientDrawable background =
                            (android.graphics.drawable.GradientDrawable) ripple.getDrawable(0);
                    assertEquals(CategoryColors.background(CategoryColors.VALUES[6],
                                    activity.getColor(R.color.light_surface)),
                            background.getColor().getDefaultColor());
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
                if (loanId > 0) db.getWritableDatabase().delete("loan_accounts", "id = ?",
                        new String[]{Long.toString(loanId)});
                db.getWritableDatabase().delete("categories", "name = ? AND deposit = 1", new String[]{category});
            }
        }
    }

    private static void clickNode(UiAutomation automation, String text) throws Exception {
        for (int attempt = 0; attempt < 20; attempt++) {
            automation.waitForIdle(100, 5000);
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(text)) {
                    if (!text.equalsIgnoreCase(node.getText() == null ? "" : node.getText().toString())) continue;
                    while (node != null && !node.isClickable()) node = node.getParent();
                    if (node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                }
            }
            Thread.sleep(100);
        }
        fail("Could not click " + text);
    }
    private static void clickDescription(Activity activity, String description) {
        View view = findDescription(activity.getWindow().getDecorView(), description);
        assertNotNull(view);
        assertTrue(view.performClick());
    }

    private static void clickText(Activity activity, String text) {
        View view = findText(activity.getWindow().getDecorView(), text);
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static View findText(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findText(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static View findDescription(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findDescription(group.getChildAt(i), description);
                if (match != null) return match;
            }
        }
        return null;
    }
}
