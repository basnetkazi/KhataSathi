package com.example.smsledger;

import android.app.UiAutomation;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.EditText;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public class RangeScreenTest {
    @org.junit.Before public void unlockTestSession() { LocalAccount.unlock(); }
    @org.junit.After public void lockTestSession() { LocalAccount.lock(); }
    @Test public void refreshExplainsInboxAccessBeforeRequestingPermission() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeTrue(context.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                clickDescription(activity.getWindow().getDecorView(), "Settings");
                View refresh = findText(activity.getWindow().getDecorView(), "Refresh SMS");
                assertNotNull(refresh);
                assertTrue(refresh.performClick());
            });
            UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
            assertNotNull(nodeByText(automation, "Import transaction SMS"));
            clickNode(nodeByText(automation, "Cancel"));
        }
    }

    @Test public void smsImportControlsLiveInSettingsAndNotTransactions() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                clickDescription(root, "Transactions");
                assertNull(findText(root, "Import messages"));
                assertNull(findText(root, "Refresh SMS"));
                assertNull(find(root, "Automatic SMS is", true, true));
                clickDescription(root, "Settings");
                assertNotNull(findText(root, "SMS import"));
                assertNotNull(findText(root, "Import messages"));
                assertNotNull(findText(root, "Refresh SMS"));
                assertNotNull(find(root, "Automatic SMS is", true, true));
                clickDescription(root, "Transactions");
                clickDescription(root, "Settings");
                assertNotNull(findText(root, "Import messages"));
                assertNotNull(findText(root, "Refresh SMS"));
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull(findText(root, "SMS import"));
                assertNotNull(findText(root, "Import messages"));
                assertNotNull(findText(root, "Refresh SMS"));
            });
        }
    }

    @Test public void customImportRequiresDateAndConfirmationBeforeRemovingAnything() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.SharedPreferences prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        String oldRange = prefs.getString("sms_lookback", null);
        String oldDate = prefs.getString("sms_custom_start", null);
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        assumeTrue(context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED);
        boolean originalDates;
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalDates = db.useNepaliDates();
            db.setNepaliDates(false);
            accountId = db.createAccount("Test " + identifier, "bank", identifier);
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    db.insert("test", 100, "Your " + identifier + " was deposited NPR 1"));
        }
        try {
            prefs.edit().remove("sms_custom_start").putString("sms_lookback", "ALL").commit();
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Settings");
                    ((Spinner) find(root, "SMS import lookback", true, false)).setSelection(4);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, "Choose custom start date"));
                    clickPrefix(root, "Choose custom start date");
                });
                clickNode(nodeByText(automation, "OK"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "Custom start:", false, true));
                    assertTrue(findText(root, "Import messages").performClick());
                });
                clickNode(nodeByText(automation, "Continue"));
                assertNotNull(nodeByText(automation, "Remove older transactions?"));
                clickNode(nodeByText(automation, "Cancel"));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertTrue(db.entries().stream().anyMatch(entry -> entry.accountId != null &&
                            entry.accountId == accountId && entry.timestamp == 100));
                }
            }
        } finally {
            android.content.SharedPreferences.Editor restore = prefs.edit();
            if (oldRange == null) restore.remove("sms_lookback"); else restore.putString("sms_lookback", oldRange);
            if (oldDate == null) restore.remove("sms_custom_start"); else restore.putString("sms_custom_start", oldDate);
            restore.commit();
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setNepaliDates(originalDates);
                db.getWritableDatabase().delete("transactions", "account_id = ?", new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void dashboardDefaultsToThirtyDaysAndKeepsAnExplicitChoice() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                Spinner range = (Spinner) find(activity.getWindow().getDecorView(),
                        "Dashboard date range", true, false);
                assertEquals(DashboardRange.Period.DAYS_30, range.getSelectedItem());
                range.setSelection(0);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.recreate();
            scenario.onActivity(activity -> {
                Spinner range = (Spinner) find(activity.getWindow().getDecorView(),
                        "Dashboard date range", true, false);
                assertEquals(DashboardRange.Period.ALL, range.getSelectedItem());
            });
        }
    }

    @Test public void settingsGroupsExpandAndKeepTheirStateOnRecreation() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                clickDescription(root, "Settings");
                assertNotNull(find(root, "Security, collapsed", true, false));
                assertFalse(findText(root, "Login & security").isShown());
                clickDescription(root, "Security, collapsed");
                assertTrue(findText(root, "Login & security").isShown());
                View header = find(root, "Security, expanded", true, false);
                ViewGroup group = (ViewGroup) header.getParent();
                assertNotNull(group.getBackground());
                assertNotNull(findText(group, "Login & security"));
                assertNull(findText(group, "Import messages"));
                clickDescription(root, "SMS import, expanded");
                assertFalse(findText(root, "Import messages").isShown());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertTrue(findText(root, "Login & security").isShown());
                assertFalse(findText(root, "Import messages").isShown());
                clickDescription(root, "SMS import, collapsed");
                assertTrue(findText(root, "Import messages").isShown());
            });
        }
    }

    @Test public void activeFilterChipsClearOnlyTheirOwnFilter() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                clickDescription(root, "Transactions");
                selectRange(root, 1);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                clickDescription(root, "Transactions category: Loan");
                ((EditText) find(root, "Search transactions", true, false)).setText("example");
                assertNotNull(findText(root, "Period: Last 90 days (clear)"));
                assertNotNull(findText(root, "Category: Loan (clear)"));
                assertNotNull(findText(root, "Search: example (clear)"));
                clickDescription(root, "Remove filter: Search: example (clear)");
                assertEquals("", ((EditText) find(root, "Search transactions", true, false)).getText().toString());
                clickDescription(root, "Remove filter: Category: Loan (clear)");
            });
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull(findText(root, "Period: Last 90 days (clear)"));
                assertNotNull(find(root, "Transactions category: All, selected", true, false));
                clickDescription(root, "Remove filter: Period: Last 90 days (clear)");
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertEquals(DashboardRange.Period.DAYS_30,
                        ((Spinner) find(root, "Transactions date range", true, false)).getSelectedItem());
                assertNull(findText(root, "ACTIVE FILTERS"));
            });
        }
    }

    @Test public void emptyRecordsActionsOpenImportAndFindOlderTransactions() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            assumeTrue(!db.hasEntries());
        }
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                clickDescription(root, "Settings");
                clickDescription(root, "SMS import, expanded");
                clickDescription(root, "Transactions");
                clickExact(root, "Open SMS import");
                assertTrue(findText(root, "Import messages").isShown());
            });
        }
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            accountId = db.createAccount("Test " + token, "bank", token);
        }
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("test", System.currentTimeMillis() - 70L * 24 * 60 * 60 * 1000,
                                "Your " + token + " was deposited NPR 1\nremark: " + token));
            }
            LocalAccount.unlock();
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    clickExact(root, "Show all dates");
                    assertNotNull(findText(root, token));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "account_id = ?",
                        new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void recordsShowPersonalRemarkOrSmsRemarkBesideCategory() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            accountId = db.createAccount("Test " + token, "bank", token);
        }
        try {
            String[] categories = new String[3];
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                long now = System.currentTimeMillis();
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("test", now, "Your " + token + " was deposited NPR 11\nremark: " + token + "first"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("test", now + 1, "Your " + token + " was deposited NPR 12. Remarks: " +
                                token + "second; Balance: 900"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED,
                        db.insert("test", now + 2, "Your " + token + " was deposited NPR 13"));
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId == null || entry.accountId != accountId) continue;
                    int index = (int) (entry.paisa / 100) - 11;
                    categories[index] = entry.category;
                    if (index == 0) {
                        categories[index] = "Gift";
                        db.update(entry.id, entry.accountId, categories[index], entry.deposit, entry.directionKnown,
                                entry.paisa, entry.included, entry.loanId, entry.currency, "Personal remark");
                    } else if (index == 1) {
                        android.content.ContentValues missingRemark = new android.content.ContentValues();
                        missingRemark.put("remark", "");
                        db.getWritableDatabase().update("transactions", missingRemark, "id = ?",
                                new String[]{Long.toString(entry.id)});
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    ((EditText) find(root, "Search transactions", true, false)).setText(token);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View first = (View) findText(root, "NPR 11.00").getParent().getParent();
                    View second = (View) findText(root, "NPR 12.00").getParent().getParent();
                    View third = (View) findText(root, "NPR 13.00").getParent().getParent();
                    View personal = findText(first, "Personal remark");
                    View sms = findText(second, token + "second");
                    View firstCategory = findText(first, categories[0]);
                    View secondCategory = findText(second, categories[1]);
                    assertNotNull(personal);
                    assertNotNull(sms);
                    assertNull(findText(first, token + "first"));
                    assertSame(firstCategory.getParent(), personal.getParent());
                    assertSame(secondCategory.getParent(), sms.getParent());
                    assertTrue(((ViewGroup) personal.getParent()).indexOfChild(firstCategory) <
                            ((ViewGroup) personal.getParent()).indexOfChild(personal));
                    assertTrue(firstCategory.getWidth() > 0);
                    assertTrue(personal.getWidth() > 0);
                    TextView categoryText = (TextView) firstCategory;
                    float natural = categoryText.getPaint().measureText(categoryText.getText().toString());
                    assertTrue(categoryText.getWidth() <= natural + 2 * activity.getResources().getDisplayMetrics().density);
                    ViewGroup emptyRow = (ViewGroup) findText(third, categories[2]).getParent();
                    assertEquals(1, emptyRow.getChildCount());
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "account_id = ?", new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void loanAccountColorAndPersonalRemarkAreEditable() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long account, loan, transaction;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            account = db.createAccount("Test " + token, "bank", token);
            loan = db.createLoan("Friend " + token, true);
            assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", System.currentTimeMillis(),
                    "Your " + token + " was withdrawn NPR 10\nremark: " + token + "original"));
            LedgerDatabase.Entry entry = null;
            for (LedgerDatabase.Entry candidate : db.entries()) {
                if (candidate.accountId != null && candidate.accountId == account) entry = candidate;
            }
            assertNotNull(entry);
            transaction = entry.id;
            db.update(entry.id, entry.accountId, entry.category, false, true, entry.paisa, true, loan, "NPR");
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Settings");
                    clickPrefix(root, "Loan accounts");
                    clickPrefix(root, "Friend " + token);
                    clickPrefix(root, "Loan color:");
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                assertNotNull(nodeByText(automation, "Loan account color"));
                AccessibilityNodeInfo colorList = scrollableNode(automation.getRootInActiveWindow());
                if (colorList != null) {
                    colorList.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                }
                AccessibilityNodeInfo blue = nodeByText(automation, "Blue");
                assertNotNull(blue);
                assertTrue("Blue option not visible: " + blue, blue.isVisibleToUser());
                clickNode(blue);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, "Loan color: Blue"));
                    clickDescription(root, "Transactions");
                    clickPrefix(root, token + "original");
                });
                assertNotNull(nodeByText(automation, "Review transaction"));
                assertNull(nodeByDescription(automation.getRootInActiveWindow(), "Loan transaction color"));
                scrollDialogTo(automation, "Your transaction remark");
                setDialogText(automation, "Your transaction remark", "My personal note");
                clickNode(nodeByText(automation, "Save"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity ->
                        assertNotNull(findText(activity.getWindow().getDecorView(), "My personal note")));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    for (LedgerDatabase.Entry entry : db.entries()) {
                        if (entry.id == transaction) {
                            assertEquals("My personal note", entry.userRemark);
                            assertEquals(CategoryColors.VALUES[6], entry.loanColor);
                            assertEquals(token + "original", entry.remark);
                            return;
                        }
                    }
                    fail("Missing transaction");
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "id = ?", new String[]{Long.toString(transaction)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(account)});
                db.getWritableDatabase().delete("loan_accounts", "id = ?", new String[]{Long.toString(loan)});
            }
        }
    }

    @Test public void transactionHandlingControlsRecordsDashboardAndCalculations() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId;
        TransactionHandling original;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            original = db.transactionHandling();
            try {
                db.setTransactionHandling(TransactionHandling.RECORDS_ONLY);
            } catch (IllegalStateException settledLoan) {
                assumeTrue("Existing settled loans prevent changing the preference", false);
            }
            accountId = db.createAccount("Test " + token, "bank", token);
            long now = System.currentTimeMillis();
            db.insert("test", now, "Your " + token + " was deposited NPR 23\nremark: " + token);
            for (LedgerDatabase.Entry entry : db.entries()) {
                if (entry.accountId != null && entry.accountId == accountId) db.setTransactionIncluded(entry.id, false);
            }
        }
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNull(findText(root, token));
                    clickDescription(root, "Transactions");
                    assertNotNull(findText(root, token));
                    clickDescription(root, "Settings");
                    clickPrefix(root, "Transaction handling:");
                });
                clickNode(nodeByText(automation, "Hide from dashboard and records; don't count"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    assertNull(findText(root, token));
                    clickDescription(root, "Settings");
                    clickPrefix(root, "Transaction handling:");
                });
                clickNode(nodeByText(automation, "Show and count in calculations"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Home");
                    assertNotNull(findText(root, token));
                    assertNotNull(findText(root, "COUNTED BY SETTING"));
                    clickDescription(root, "Transactions");
                    assertNotNull(findText(root, token));
                });
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertEquals(TransactionHandling.COUNT, db.transactionHandling());
                    for (LedgerDatabase.Entry entry : db.entries()) {
                        if (entry.accountId != null && entry.accountId == accountId) {
                            assertFalse(entry.included);
                            assertTrue(entry.countsForTotals);
                        }
                    }
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "account_id = ?", new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                db.setTransactionHandling(original);
            }
        }
    }

    @Test public void dashboardAccountsFilterRecreatesAndCarriesIntoRecords() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long first, second, loan, unassigned = -1;
        String monthDescription;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            assumeTrue("Requires an empty ledger", db.accounts().isEmpty() && db.loans().isEmpty() &&
                    db.entries().isEmpty());
            MonthlyActivity history = MonthlyActivity.forDate(LocalDate.now(), db.useNepaliDates());
            monthDescription = history.months.get(5).label + (history.nepali ? " BS" : " AD");
            first = db.createAccount("First " + token, "bank", token + "A");
            second = db.createAccount("Second " + token, "wallet", token + "B");
            loan = db.createLoan("Loan " + token, true);
            long now = System.currentTimeMillis();
            db.insert("test", now, "Your " + token + "A was deposited NPR 11\nremark: " + token + "A");
            db.insert("test", now + 1, "Your " + token + "B was deposited NPR 22\nremark: " + token + "secondrecord");
            db.insert("test", now + 2, "Your " + token + "B was withdrawn NPR 7\nremark: " + token + "loan");
            db.insert("test", now + 3, "Your " + token + "B was deposited NPR 33\nremark: " + token + "unassigned");
            for (LedgerDatabase.Entry entry : db.entries()) {
                if (entry.accountId != null && entry.accountId == second && !entry.deposit) {
                    db.update(entry.id, entry.accountId, entry.category, false, true, entry.paisa, true, loan, "NPR");
                } else if (entry.remark.equals(token + "unassigned")) {
                    unassigned = entry.id;
                    db.update(entry.id, null, entry.category, true, true, entry.paisa, true, null, "NPR");
                }
            }
            assertTrue(unassigned > 0);
        }
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "NPR net income positive 66.00", true, false));
                    clickDescription(root, "Dashboard account filter");
                });
                clickNode(nodeByText(automation, "Clear all"));
                clickNode(nodeByText(automation, "First " + token + " (Bank)"));
                clickNode(nodeByText(automation, "Apply"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "A"));
                    assertNull(findText(root, token + "secondrecord"));
                    assertNull(findText(root, token + "unassigned"));
                    assertNotNull(find(root, "NPR net income positive 11.00", true, false));
                    assertNotNull(findText(root, "Total income: NPR 11.00"));
                    assertNotNull(find(root, monthDescription + ", NPR income 11.00, expenses 0.00", true, false));
                    assertNotNull(find(root, "Open loan accounts. All-time open loans: lent, to receive NPR 7.00",
                            true, true));
                    clickDescription(root, "Dashboard account filter");
                });
                clickNode(nodeByText(automation, "Unassigned transactions"));
                clickNode(nodeByText(automation, "Apply"));
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "A"));
                    assertNotNull(findText(root, token + "unassigned"));
                    assertNull(findText(root, token + "secondrecord"));
                    assertNotNull(find(root, "NPR net income positive 44.00", true, false));
                    assertNotNull(findText(root, "Total income: NPR 44.00"));
                    assertNotNull(find(root, monthDescription + ", NPR income 44.00, expenses 0.00", true, false));
                    clickDescription(root, "Show income transactions for selected period");
                    assertNotNull(findText(root, token + "A"));
                    assertNotNull(findText(root, token + "unassigned"));
                    assertNull(findText(root, token + "secondrecord"));
                    clickPrefix(root, "Accounts: 2 selected (clear)");
                    assertNotNull(findText(root, token + "secondrecord"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (unassigned > 0) db.getWritableDatabase().delete("transactions", "id = ?",
                        new String[]{Long.toString(unassigned)});
                for (long id : new long[]{first, second}) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?", new String[]{Long.toString(id)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(id)});
                }
                db.getWritableDatabase().delete("loan_accounts", "id = ?", new String[]{Long.toString(loan)});
            }
        }
    }

    @Test public void dashboardLoanBalancesAreAllTimeAndOpenLoanAccounts() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String person = "Person " + token;
        long accountId = -1;
        long loanId = -1;
        long borrowedId = -1;
        boolean originalUsd;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalUsd = db.showDashboardUsd();
            db.setShowDashboardUsd(true);
        }
        try {
            LoanOverview totals;
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + token, "bank", token);
                loanId = db.createLoan(person, true);
                borrowedId = db.createLoan("Borrowed " + token, false);
                long timestamp = LocalDate.now().minusDays(180).atTime(12, 0).atZone(ZoneId.systemDefault())
                        .toInstant().toEpochMilli();
                db.insert("test", timestamp, "Your " + token + " was deposited NPR 20\nremark: " + token + "in");
                db.insert("test", timestamp + 1, "Your " + token + " was withdrawn NPR 30\nremark: " + token + "out");
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId) {
                        db.update(entry.id, entry.accountId, entry.category, entry.deposit, true,
                                entry.paisa, true, loanId, "NPR");
                    }
                }
                db.saveLoanAdjustment(null, loanId, true, 999900, "NPR", "cash");
                db.saveLoanAdjustment(null, loanId, true, 77700, "USD", "legacy");
                db.saveLoanAdjustment(null, borrowedId, true, 12000, "NPR", "opening");
                totals = LoanOverview.from(db.loans(), db.entries(), db.loanAdjustments());
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View section = find(root, "Open loan accounts.", true, true);
                    assertNotNull(section);
                    assertNull(findText(section, "View loan accounts >"));
                    assertNotNull(findText(section, "Open balances - all time"));
                    View inLabel = findText(section, "Lent - to receive");
                    View outLabel = findText(section, "Borrowed - to pay");
                    ViewGroup inColumn = (ViewGroup) inLabel.getParent();
                    ViewGroup outColumn = (ViewGroup) outLabel.getParent();
                    assertSame(inColumn.getParent(), outColumn.getParent());
                    TextView inAmount = (TextView) inColumn.getChildAt(2);
                    TextView outAmount = (TextView) outColumn.getChildAt(2);
                    assertEquals(3, inColumn.getChildCount());
                    assertEquals(3, outColumn.getChildCount());
                    assertEquals("NPR " + LedgerTotals.format(totals.npr.lent), inAmount.getText().toString());
                    assertEquals("NPR " + LedgerTotals.format(totals.npr.borrowed), outAmount.getText().toString());
                    assertEquals(0xff196743, inAmount.getCurrentTextColor());
                    assertEquals(0xffa23232, outAmount.getCurrentTextColor());
                    selectDashboardRange(root, 5);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View section = find(root, "Open loan accounts.", true, true);
                    ViewGroup inColumn = (ViewGroup) findText(section, "Lent - to receive").getParent();
                    ViewGroup outColumn = (ViewGroup) findText(section, "Borrowed - to pay").getParent();
                    assertEquals("NPR " + LedgerTotals.format(totals.npr.lent),
                            ((TextView) inColumn.getChildAt(2)).getText().toString());
                    assertEquals("NPR " + LedgerTotals.format(totals.npr.borrowed),
                            ((TextView) outColumn.getChildAt(2)).getText().toString());
                    assertTrue(section.performClick());
                    assertNotNull(findText(root, person));
                    assertNotNull(findText(root, "Back to dashboard"));
                    clickPrefix(root, person);
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, "Manual adjustments"));
                    activity.onBackPressed();
                    assertNotNull(findText(root, "Back to dashboard"));
                    activity.onBackPressed();
                    assertNotNull(find(root, "Open loan accounts.", true, true));
                    clickDescription(root, "Settings");
                    clickPrefix(root, "Loan accounts");
                    assertNotNull(findText(root, "Back to settings"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setShowDashboardUsd(originalUsd);
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
                if (loanId > 0) db.getWritableDatabase().delete("loan_accounts", "id = ?",
                        new String[]{Long.toString(loanId)});
                if (borrowedId > 0) db.getWritableDatabase().delete("loan_accounts", "id = ?",
                        new String[]{Long.toString(borrowedId)});
            }
        }
    }

    @Test public void dashboardTilesOpenMatchingTransactionFilterAndPeriod() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                for (int days : new int[]{5, 60}) {
                    long timestamp = LocalDate.now().minusDays(days).atTime(12, 0)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    String direction = days == 5 ? "deposited" : "withdrawn";
                    db.insert("test", timestamp, "Your " + identifier + " was " + direction +
                            " NPR 100\nremark: " + identifier + days);
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNull(findText(root, "View transactions >"));
                    clickDescription(root, "Show income transactions for selected period");
                    assertNotNull(find(root, "Transactions category: Income, selected", true, false));
                    assertNotNull(findText(root, identifier + "5"));
                    assertNull(findText(root, identifier + "60"));
                    assertEquals(DashboardRange.Period.CUSTOM,
                            ((Spinner) find(root, "Transactions date range", true, false)).getSelectedItem());
                    clickDescription(root, "Home");
                    selectDashboardRange(root, 8);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Show expense transactions for selected period");
                    assertNotNull(find(root, "Transactions category: Expense, selected", true, false));
                    assertNotNull(findText(root, identifier + "60"));
                    assertNull(findText(root, identifier + "5"));
                    clickDescription(root, "Home");
                    selectDashboardRange(root, 0);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Show income transactions for selected period");
                    assertEquals(DashboardRange.Period.ALL,
                            ((Spinner) find(root, "Transactions date range", true, false)).getSelectedItem());
                    assertNotNull(find(root, "Transactions category: Income, selected", true, false));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertEquals(DashboardRange.Period.ALL,
                            ((Spinner) find(root, "Transactions date range", true, false)).getSelectedItem());
                    assertNotNull(find(root, "Transactions category: Income, selected", true, false));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
            }
        }
    }

    @Test public void dashboardUsdPreferenceHidesUsdWithoutRemovingTransactions() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        boolean originalUsd;
        String currentMonthPrefix;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalUsd = db.showDashboardUsd();
            MonthlyActivity history = MonthlyActivity.forDate(LocalDate.now(), db.useNepaliDates());
            currentMonthPrefix = history.months.get(5).label + (history.nepali ? " BS" : " AD") + ", NPR income ";
            db.setShowDashboardUsd(true);
        }
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                long now = System.currentTimeMillis();
                db.insert("test", now, "Your " + identifier + " was deposited NPR 20\nremark: " + identifier + "npr");
                db.insert("test", now + 1, "Your " + identifier + " was deposited USD 30\nremark: " + identifier + "usd");
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Chart currency USD");
                    clickDescription(root, "Category chart currency USD");
                    assertNotNull(findText(root, identifier + "usd"));
                    clickDescription(root, "Settings");
                    ((CheckBox) findText(root, "Show USD on dashboard")).setChecked(false);
                    clickDescription(root, "Home");
                    assertNull(find(root, "USD net income", true, true));
                    assertNull(find(root, "Chart currency USD", true, true));
                    assertNull(find(root, "Category chart currency USD", true, true));
                    assertNotNull(find(root, "Category pie chart, income, NPR", true, true));
                    assertNotNull(find(root, currentMonthPrefix, true, true));
                    assertNull(findText(root, identifier + "usd"));
                    assertNotNull(findText(root, identifier + "npr"));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNull(find(root, "USD net income", true, true));
                    clickDescription(root, "Transactions");
                    assertNotNull(findText(root, identifier + "usd"));
                    clickDescription(root, "Settings");
                    CheckBox showUsd = (CheckBox) findText(root, "Show USD on dashboard");
                    assertFalse(showUsd.isChecked());
                    showUsd.setChecked(true);
                    clickDescription(root, "Home");
                    assertNotNull(find(root, "USD net income", true, true));
                    assertNotNull(find(root, "Chart currency USD, selected", true, false));
                    assertNotNull(find(root, "Category chart currency USD, selected", true, false));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setShowDashboardUsd(originalUsd);
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
            }
        }
    }

    @Test public void dashboardChartKeepsCurrenciesSeparateAndColorsCardByNprNet() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        boolean originalDates;
        boolean originalUsd;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalDates = db.useNepaliDates();
            originalUsd = db.showDashboardUsd();
            db.setShowDashboardUsd(true);
        }
        try {
            MonthlyActivity history;
            LedgerTotals npr;
            LedgerTotals usd;
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setNepaliDates(false);
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                LocalDate today = LocalDate.now();
                long timestamp = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                db.insert("test", timestamp, "Your " + identifier + " was withdrawn NPR 1000000000");
                db.insert("test", timestamp + 1, "Your " + identifier + " was deposited USD 1000000000");
                db.insert("test", today.minusDays(60).atTime(12, 0).atZone(ZoneId.systemDefault())
                        .toInstant().toEpochMilli(), "Your " + identifier + " was deposited NPR 2000000020");
                DashboardRange range = DashboardRange.forPeriod(DashboardRange.Period.DAYS_30, today, null, null);
                npr = LedgerTotals.forCurrency(db.entries(range, ZoneId.systemDefault()), "NPR");
                usd = LedgerTotals.forCurrency(db.entries(range, ZoneId.systemDefault()), "USD");
                history = MonthlyActivity.forDate(today, false);
                history.addAll(db.entries(new DashboardRange(history.months.get(0).start, today),
                        ZoneId.systemDefault()), ZoneId.systemDefault());
            }
            java.math.BigInteger nprNet = npr.income().subtract(npr.expenses());
            java.math.BigInteger usdNet = usd.income().subtract(usd.expenses());
            assertTrue(nprNet.signum() < 0);
            assertTrue(usdNet.signum() > 0);
            MonthlyActivity.Month current = history.months.get(5);
            String nprDescription = current.label + " AD, NPR income " +
                    LedgerTotals.format(current.npr.income()) + ", expenses " + LedgerTotals.format(current.npr.expenses());
            String usdDescription = current.label + " AD, USD income " +
                    LedgerTotals.format(current.usd.income()) + ", expenses " + LedgerTotals.format(current.usd.expenses());
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View negative = find(root, "NPR net income negative " + LedgerTotals.format(nprNet), true, false);
                    View positive = find(root, "USD net income positive " + LedgerTotals.format(usdNet), true, false);
                    assertNotNull(negative);
                    assertNotNull(positive);
                    assertSame(negative.getParent(), positive.getParent());
                    assertNull(negative.getBackground());
                    assertNull(positive.getBackground());
                    assertEquals(0xffe8cfca, ((android.graphics.drawable.GradientDrawable)
                            ((View) negative.getParent()).getBackground()).getColor().getDefaultColor());
                    ViewGroup column = (ViewGroup) find(root, nprDescription, true, false);
                    assertNotNull(column);
                    ViewGroup bars = (ViewGroup) column.getChildAt(0);
                    assertTrue(bars.getChildAt(1).getLayoutParams().height > 0);
                    android.graphics.drawable.GradientDrawable expenseBar =
                            (android.graphics.drawable.GradientDrawable) bars.getChildAt(1).getBackground();
                    assertEquals(0xfff3c1bc, expenseBar.getColor().getDefaultColor());
                    android.graphics.Bitmap barImage = android.graphics.Bitmap.createBitmap(
                            60, 80, android.graphics.Bitmap.Config.ARGB_8888);
                    expenseBar.setBounds(0, 0, 60, 80);
                    expenseBar.draw(new android.graphics.Canvas(barImage));
                    boolean hasBorder = false;
                    for (int x = 0; x < 10; x++) {
                        if (barImage.getPixel(x, 40) == 0xffc97169) hasBorder = true;
                    }
                    assertTrue(hasBorder);
                    assertEquals(0xfff3c1bc, barImage.getPixel(30, 40));
                    barImage.recycle();
                    clickDescription(root, "Chart currency USD");
                    assertNotNull(find(root, usdDescription, true, false));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "Chart currency USD, selected", true, false));
                    assertNotNull(find(root, usdDescription, true, false));
                    selectDashboardRange(root, 8);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View positive = find(root, "NPR net income positive ", true, true);
                    assertNotNull(positive);
                    assertEquals(0xffc7e1d1, ((android.graphics.drawable.GradientDrawable)
                            ((View) positive.getParent()).getBackground()).getColor().getDefaultColor());
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setNepaliDates(originalDates);
                db.setShowDashboardUsd(originalUsd);
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
            }
        }
    }

    @Test public void categoryPieTabsFollowDashboardPeriodAndKeepCurrenciesSeparate() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String[] categories = {"Income " + token, "Expense " + token, "USD " + token, "Older " + token};
        long accountId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + token, "bank", token);
                db.addCategory(categories[0], true, CategoryColors.VALUES[6]);
                for (int i = 1; i < categories.length; i++) db.addCategory(categories[i], false);
                int[] days = {2, 3, 4, 60};
                for (int i = 0; i < days.length; i++) {
                    long timestamp = LocalDate.now().minusDays(days[i]).atTime(12, 0)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    String direction = i == 0 ? "deposited" : "withdrawn";
                    String currency = i == 2 ? "USD" : "NPR";
                    db.insert("test", timestamp, "Your " + token + " was " + direction +
                            " " + currency + " 100\nremark: " + token + i);
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId == null || entry.accountId != accountId) continue;
                    for (int i = 0; i < categories.length; i++) {
                        if (entry.remark.equals(token + i)) {
                            db.update(entry.id, entry.accountId, categories[i], i == 0, true,
                                    entry.paisa, true, null, entry.currency);
                        }
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    View title = findText(root, "Categories - selected period");
                    View trend = findText(root, "Income & expenses - last 6 months");
                    assertNotNull(title);
                    assertSame(title.getParent(), trend.getParent());
                    ViewGroup parent = (ViewGroup) title.getParent();
                    assertTrue(parent.indexOfChild(title) < parent.indexOfChild(trend));
                    assertNotNull(find(root, "Category chart Income, selected", true, false));
                    assertNotNull(findText(root, categories[0]));
                    assertNull(findText(root, categories[1]));
                    assertNotNull(find(root, "Category pie chart, income, NPR", true, true));
                    clickDescription(root, "Category chart Expenses");
                    assertNotNull(findText(root, categories[1]));
                    assertNull(findText(root, categories[3]));
                    assertNull(findText(root, categories[0]));
                    clickDescription(root, "Category chart currency USD");
                    assertNotNull(findText(root, categories[2]));
                    assertNull(findText(root, categories[1]));
                    clickDescription(root, "Category chart currency NPR");
                    selectDashboardRange(root, 8);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, categories[1]));
                    assertNotNull(findText(root, categories[3]));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "Category chart Expenses, selected", true, false));
                    assertNotNull(find(root, "Category chart currency NPR, selected", true, false));
                    assertNotNull(findText(root, categories[3]));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
                for (String category : categories) {
                    db.getWritableDatabase().delete("categories", "name = ?", new String[]{category});
                }
            }
        }
    }

    @Test public void newAutomaticRecordRefreshesVisibleRecords() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            accountId = db.createAccount("Test " + identifier, "bank", identifier);
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity.getWindow().getDecorView(), "Transactions");
                    assertNull(findText(activity.getWindow().getDecorView(), identifier));
                });
                SmsReceiver.recordIncoming(context, "test", System.currentTimeMillis(),
                        "Your " + identifier + " was deposited NPR 100\nremark: " + identifier);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity ->
                        assertNotNull(findText(activity.getWindow().getDecorView(), identifier)));
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "account_id = ?",
                        new String[]{Long.toString(accountId)});
                db.getWritableDatabase().delete("accounts", "id = ?",
                        new String[]{Long.toString(accountId)});
            }
        }
    }

    @Test public void recordsFilterAndCustomPickerFollowDatePreference() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        List<Long> transactionIds = new ArrayList<>();
        long accountId = -1;
        boolean originalPreference;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalPreference = db.useNepaliDates();
        }
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setNepaliDates(true);
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                for (int days : new int[]{5, 60, 100, 150}) {
                    long timestamp = LocalDate.now().minusDays(days).atTime(12, 0)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", timestamp,
                            "Your " + identifier + " was deposited NPR 100\nremark: " + identifier + days));
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId) transactionIds.add(entry.id);
                }
                assertEquals(4, transactionIds.size());
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    clickDescription(activity.getWindow().getDecorView(), "Transactions");
                    assertNotNull(findText(activity.getWindow().getDecorView(), identifier + "5"));
                    assertNull(findText(activity.getWindow().getDecorView(), identifier + "60"));
                    selectRange(activity.getWindow().getDecorView(), 1);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), identifier + "60"));
                    assertNull(findText(activity.getWindow().getDecorView(), identifier + "100"));
                    selectRange(activity.getWindow().getDecorView(), 2);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), identifier + "100"));
                    assertNull(findText(activity.getWindow().getDecorView(), identifier + "150"));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    assertNotNull(findText(activity.getWindow().getDecorView(), identifier + "100"));
                    Spinner period = (Spinner) find(activity.getWindow().getDecorView(),
                            "Transactions date range", true, false);
                    assertEquals(DashboardRange.Period.DAYS_120, period.getSelectedItem());
                    selectRange(activity.getWindow().getDecorView(), 4);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> clickPrefix(activity.getWindow().getDecorView(), "From:"));
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                assertNotNull(nodeByText(automation, "Start date (BS)"));
                assertNotNull(nodeByText(automation, "Year"));
                assertNotNull(nodeByText(automation, "Month"));
                assertNotNull(nodeByText(automation, "Day"));
                clickNode(nodeByText(automation, "Set date"));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    db.setNepaliDates(false);
                }
                scenario.onActivity(activity -> {
                    clickDescription(activity.getWindow().getDecorView(), "Settings");
                    clickDescription(activity.getWindow().getDecorView(), "Transactions");
                    View from = find(activity.getWindow().getDecorView(), "From:", false, true);
                    assertTrue(((TextView) from).getText().toString().contains(" AD"));
                    clickPrefix(activity.getWindow().getDecorView(), "From:");
                });
                assertNotNull(nodeByText(automation, "OK"));
                assertNull(nodeByDescription(automation.getRootInActiveWindow(), "BS year"));
                clickNode(nodeByText(automation, "Cancel"));
                scenario.onActivity(activity -> {
                    clickDescription(activity.getWindow().getDecorView(), "Home");
                    selectDashboardRange(activity.getWindow().getDecorView(), 3);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                DashboardRange lastMonth = DashboardRange.forPeriod(
                        DashboardRange.Period.LAST_MONTH, LocalDate.now(), null, null);
                scenario.onActivity(activity -> {
                    String label = CalendarDates.dateLabel(lastMonth.start, true) + " - " +
                            CalendarDates.dateLabel(lastMonth.end, true);
                    assertNotNull(findText(activity.getWindow().getDecorView(), label));
                    selectDashboardRange(activity.getWindow().getDecorView(), 10);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> clickPrefix(activity.getWindow().getDecorView(), "From:"));
                assertNotNull(nodeByText(automation, "OK"));
                clickNode(nodeByText(automation, "Cancel"));
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    db.setNepaliDates(true);
                }
                scenario.onActivity(activity -> {
                    clickDescription(activity.getWindow().getDecorView(), "Transactions");
                    clickDescription(activity.getWindow().getDecorView(), "Home");
                    clickPrefix(activity.getWindow().getDecorView(), "From:");
                });
                assertNotNull(nodeByText(automation, "Start date (BS)"));
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.setNepaliDates(originalPreference);
                for (Long id : transactionIds) {
                    db.getWritableDatabase().delete("transactions", "id = ? AND account_id = ?",
                            new String[]{Long.toString(id), Long.toString(accountId)});
                }
                if (accountId > 0) db.getWritableDatabase().delete("accounts",
                        "id = ? AND NOT EXISTS (SELECT 1 FROM transactions WHERE account_id = ?)",
                        new String[]{Long.toString(accountId), Long.toString(accountId)});
            }
        }
    }

    @Test public void categoryRuleEditorKeepsDraftAndConfirmsUpdatingExistingRecords() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        CategoryRule originalDeposit;
        CategoryRule originalWithdrawal;
        long transactionId;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalDeposit = db.categoryRule(true);
            originalWithdrawal = db.categoryRule(false);
            assumeTrue(db.categories(true).contains("Gift") && db.categories(false).contains("Food & dining"));
            assumeTrue("Requires an empty ledger to avoid recategorizing unrelated records",
                    db.entries().isEmpty() && db.accounts().isEmpty());
            db.saveCategoryRules(null, null);
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    db.insert("test", System.currentTimeMillis(), "Deposit NPR 10"));
            transactionId = db.entries().get(0).id;
        }
        try {
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Settings");
                    clickPrefix(root, "Default import categories");
                    ((CheckBox) findText(root, "Apply default category to deposits")).setChecked(true);
                    ((EditText) find(root, "Deposit minimum amount", true, false)).setText("1.50");
                    Spinner category = (Spinner) find(root, "Deposit rule category", true, false);
                    for (int i = 0; i < category.getCount(); i++) {
                        if ("Gift".equals(category.getItemAtPosition(i))) category.setSelection(i);
                    }
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertTrue(findText(root, "Apply default category to deposits").isShown());
                    assertFalse(findText(root, "Apply default category to withdrawals").isShown());
                    assertTrue(findText(root, "Withdrawals").performClick());
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertFalse(findText(root, "Apply default category to deposits").isShown());
                    ((CheckBox) findText(root, "Apply default category to withdrawals")).setChecked(true);
                    ((EditText) find(root, "Withdrawal maximum amount", true, false)).setText("5");
                    ((Spinner) find(root, "Withdrawal rule currency", true, false)).setSelection(1);
                    Spinner category = (Spinner) find(root, "Withdrawal rule category", true, false);
                    for (int i = 0; i < category.getCount(); i++) {
                        if ("Food & dining".equals(category.getItemAtPosition(i))) category.setSelection(i);
                    }
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertTrue(findText(root, "Save default categories").performClick());
                    assertTrue(findText(root, "Apply default category to deposits").isShown());
                    ((EditText) find(root, "Deposit maximum amount", true, false)).setText("20");
                    assertTrue(findText(root, "Withdrawals").performClick());
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "Withdrawal defaults, selected", true, false));
                    assertTrue(findText(root, "Apply default category to withdrawals").isShown());
                    assertEquals("5", ((EditText) find(root, "Withdrawal maximum amount", true, false))
                            .getText().toString());
                    assertEquals("USD", ((Spinner) find(root, "Withdrawal rule currency", true, false)).getSelectedItem());
                    assertTrue(((CheckBox) findText(root, "Apply default category to deposits")).isChecked());
                    assertEquals("1.50", ((EditText) find(root, "Deposit minimum amount", true, false))
                            .getText().toString());
                    assertEquals("Gift", ((Spinner) find(root, "Deposit rule category", true, false)).getSelectedItem());
                    assertTrue(findText(root, "Save default categories").performClick());
                });
                UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                assertNotNull(nodeByText(automation, "Update matching transactions?"));
                clickNode(nodeByText(automation, "Cancel"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertEquals("Uncategorized", db.entries().get(0).category);
                    assertNull(db.categoryRule(true));
                }
                scenario.onActivity(activity ->
                        assertTrue(findText(activity.getWindow().getDecorView(), "Save default categories").performClick()));
                clickNode(nodeByText(automation, "Save and update"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                try (LedgerDatabase db = new LedgerDatabase(context)) {
                    assertEquals(150, db.categoryRule(true).minimum);
                    assertEquals(2000, db.categoryRule(true).maximum);
                    assertEquals("Gift", db.categoryRule(true).category);
                    assertEquals("USD", db.categoryRule(false).currency);
                    assertEquals(500, db.categoryRule(false).maximum);
                    assertEquals("Food & dining", db.categoryRule(false).category);
                    assertEquals("Gift", db.entries().get(0).category);
                }
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                db.getWritableDatabase().delete("transactions", "id = ?", new String[]{Long.toString(transactionId)});
                db.saveCategoryRules(originalDeposit, originalWithdrawal);
            }
        }
    }

    @Test public void uncategorizedFilterSurvivesRecreationAndCombinesWithDateRange() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        CategoryRule originalDeposit;
        CategoryRule originalWithdrawal;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalDeposit = db.categoryRule(true);
            originalWithdrawal = db.categoryRule(false);
            db.saveCategoryRules(null, null);
        }
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                for (int days : new int[]{5, 6, 60}) {
                    long timestamp = LocalDate.now().minusDays(days).atTime(12, 0)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    db.insert("test", timestamp, "Your " + identifier +
                            " was deposited NPR 100\nremark: " + identifier + days);
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId &&
                            entry.remark.equals(identifier + "6")) {
                        db.update(entry.id, entry.accountId, "Gift", true, true,
                                entry.paisa, true, null, "NPR");
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    assertNotNull(findText(root, identifier + "6"));
                    clickDescription(root, "Transactions category: Uncategorized");
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(find(root, "Transactions category: Uncategorized, selected", true, false));
                    assertNotNull(findText(root, identifier + "5"));
                    assertNull(findText(root, identifier + "6"));
                    assertNull(findText(root, identifier + "60"));
                    selectRange(root, 1);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, identifier + "60"));
                    assertNull(findText(root, identifier + "6"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?",
                            new String[]{Long.toString(accountId)});
                }
                db.saveCategoryRules(originalDeposit, originalWithdrawal);
            }
        }
    }

    @Test public void transactionSearchCombinesWithFiltersAndSurvivesRecreation() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String accountName = "Alpha" + token;
        String category = "Rent" + token;
        long accountId = -1;
        long loanId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount(accountName, "bank", token);
                loanId = db.createLoan("Morgan" + token, true);
                for (int days : new int[]{5, 60}) {
                    long timestamp = LocalDate.now().minusDays(days).atTime(12, 0)
                            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", timestamp,
                            "Your " + token + " was withdrawn NPR 1234.56\nremark: " + token + days));
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId != null && entry.accountId == accountId && entry.remark.equals(token + "5")) {
                        db.update(entry.id, entry.accountId, category, false, true, entry.paisa, true, loanId, "NPR");
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    assertNull(findText(root, "Review and organize your bank messages."));
                    EditText input = (EditText) find(root, "Search transactions", true, false);
                    assertNotNull(input);
                    assertEquals("Search transactions or remarks", input.getHint().toString());
                    assertTrue(input.isSingleLine());
                    for (String query : new String[]{"1,234.56", accountName.toLowerCase(), token,
                            "morgan" + token.toLowerCase(), category.toLowerCase()}) {
                        input.setText(query);
                        assertNotNull(query, findText(root, token + "5"));
                        assertNull(findText(root, token + "60"));
                    }
                    input.setText("not-found-" + token);
                    assertNotNull(findText(root, "No matching transactions"));
                    input.setText("1,234.56");
                    selectRange(root, 1);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "60"));
                    clickDescription(root, "Transactions category: Loan");
                    assertNotNull(findText(root, token + "5"));
                    assertNull(findText(root, token + "60"));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    EditText input = (EditText) find(root, "Search transactions", true, false);
                    assertEquals("1,234.56", input.getText().toString());
                    assertTrue(input.getWidth() - input.getCompoundPaddingLeft() - input.getCompoundPaddingRight()
                            >= input.getPaint().measureText(input.getHint().toString()));
                    View searchBar = (View) input.getParent();
                    assertTrue(searchBar.getRight() <= ((View) searchBar.getParent()).getWidth());
                    assertNotNull(findText(root, token + "5"));
                    assertNull(findText(root, token + "60"));
                    input.setText("");
                    assertNotNull(findText(root, token + "5"));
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
                db.getWritableDatabase().delete("categories", "name = ?", new String[]{category});
            }
        }
    }

    @Test public void amountFilterCombinesWithOtherFiltersAndSurvivesRecreation() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Filter " + token, "bank", token);
                long now = System.currentTimeMillis();
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", now,
                        "Your " + token + " was withdrawn NPR 100\nremark: " + token + "lower"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", now,
                        "Your " + token + " was deposited NPR 150.25\nremark: " + token + "middle"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", now,
                        "Your " + token + " was withdrawn USD 200\nremark: " + token + "upper"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", now,
                        "Your " + token + " was withdrawn NPR 201\nremark: " + token + "outside"));
                assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test",
                        now - 60L * 24 * 60 * 60 * 1000,
                        "Your " + token + " was withdrawn NPR 100\nremark: " + token + "old"));
            }
            UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    ((EditText) find(root, "Search transactions", true, false)).setText(token);
                    clickPrefix(root, "Amount: Any");
                });
                setDialogText(automation, "Minimum amount (optional)", "201");
                setDialogText(automation, "Maximum amount (optional)", "100");
                clickNode(nodeByText(automation, "Apply"));
                assertNotNull(nodeByText(automation, "Filter by amount"));
                setDialogText(automation, "Minimum amount (optional)", "100");
                setDialogText(automation, "Maximum amount (optional)", "200");
                clickNode(nodeByText(automation, "Apply"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "lower"));
                    assertNotNull(findText(root, token + "middle"));
                    assertNotNull(findText(root, token + "upper"));
                    assertNull(findText(root, token + "outside"));
                    assertNull(findText(root, token + "old"));
                    clickDescription(root, "Transactions category: Expense");
                    assertNull(findText(root, token + "middle"));
                    assertNotNull(findText(root, token + "lower"));
                });
                scenario.recreate();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, "Amount: 100.00 - 200.00"));
                    assertNull(findText(root, token + "middle"));
                    assertNotNull(findText(root, token + "lower"));
                    selectRange(root, 1);
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "old"));
                    clickExact(root, "Amount: 100.00 - 200.00");
                });
                clickNode(nodeByText(automation, "Exact amount"));
                setDialogText(automation, "Exact amount", "200");
                clickNode(nodeByText(automation, "Apply"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, token + "upper"));
                    assertNull(findText(root, token + "lower"));
                    assertNull(findText(root, token + "old"));
                    clickExact(root, "Amount: 200.00");
                });
                clickNode(nodeByText(automation, "Clear"));
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    assertNotNull(findText(root, "Amount: Any"));
                    assertNotNull(findText(root, token + "outside"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
            }
        }
    }

    @Test public void transactionAccountAndTimeHaveCompactSpacingWithoutClippingTime() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String token = "T" + UUID.randomUUID().toString().replace("-", "");
        String shortName = "A" + token.substring(0, 5);
        String longName = "Very long personal bank account name " + token;
        long shortAccount = -1;
        long longAccount = -1;
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                shortAccount = db.createAccount(shortName, "bank", token + "1");
                longAccount = db.createAccount(longName, "bank", token + "2");
                long now = System.currentTimeMillis();
                db.insert("test", now, "Your " + token + "1 was deposited NPR 10\nremark: " + token + "short");
                db.insert("test", now + 1, "Your " + token + "2 was withdrawn NPR 10\nremark: " + token + "long");
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> clickDescription(activity.getWindow().getDecorView(), "Transactions"));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    ViewGroup shortDetails = (ViewGroup) findText(root, token + "short").getParent().getParent();
                    ViewGroup longDetails = (ViewGroup) findText(root, token + "long").getParent().getParent();
                    ViewGroup shortHeading = (ViewGroup) shortDetails.getChildAt(0);
                    ViewGroup longHeading = (ViewGroup) longDetails.getChildAt(0);
                    TextView shortTitle = (TextView) shortHeading.getChildAt(0);
                    TextView longTitle = (TextView) longHeading.getChildAt(0);
                    TextView shortTime = (TextView) shortHeading.getChildAt(1);
                    TextView longTime = (TextView) longHeading.getChildAt(1);
                    assertEquals(shortName, shortTitle.getText().toString());
                    assertEquals(longName, longTitle.getText().toString());
                    float natural = shortTitle.getPaint().measureText(shortName);
                    float tolerance = 2 * activity.getResources().getDisplayMetrics().density;
                    assertTrue(shortTitle.getWidth() <= natural + tolerance);
                    assertEquals(shortTitle.getRight(), shortTime.getLeft());
                    assertEquals(longTitle.getRight(), longTime.getLeft());
                    assertTrue(longTitle.getLayout().getEllipsisCount(0) > 0);
                    assertTrue(longTime.getRight() <= longHeading.getWidth());
                    assertEquals(0, longTime.getLayout().getEllipsisCount(0));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                for (long accountId : new long[]{shortAccount, longAccount}) {
                    if (accountId <= 0) continue;
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?", new String[]{Long.toString(accountId)});
                }
            }
        }
    }

    @Test public void recordsCategoryTabsFilterLoansIncomeAndExpenses() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String identifier = "T" + UUID.randomUUID().toString().replace("-", "");
        long accountId = -1;
        long loanId = -1;
        CategoryRule originalDeposit;
        CategoryRule originalWithdrawal;
        try (LedgerDatabase db = new LedgerDatabase(context)) {
            originalDeposit = db.categoryRule(true);
            originalWithdrawal = db.categoryRule(false);
            db.saveCategoryRules(null, null);
        }
        try {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                accountId = db.createAccount("Test " + identifier, "bank", identifier);
                loanId = db.createLoan("Test " + identifier, true);
                long timestamp = LocalDate.now().atTime(12, 0)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String[] directions = {"deposited", "withdrawn", "withdrawn", "deposited"};
                String[] suffixes = {"income", "expense", "loan", "uncategorized"};
                for (int i = 0; i < directions.length; i++) {
                    assertEquals(LedgerDatabase.ImportResult.INSERTED, db.insert("test", timestamp + i,
                            "Your " + identifier + " was " + directions[i] +
                                    " NPR 100\nremark: " + identifier + suffixes[i]));
                }
                for (LedgerDatabase.Entry entry : db.entries()) {
                    if (entry.accountId == null || entry.accountId != accountId) continue;
                    if (entry.remark.equals(identifier + "income")) {
                        db.update(entry.id, entry.accountId, "Salary", true, true, entry.paisa, true, null, "NPR");
                    } else if (entry.remark.equals(identifier + "expense")) {
                        db.update(entry.id, entry.accountId, "Shopping", false, true, entry.paisa, false, null, "NPR");
                    } else if (entry.remark.equals(identifier + "loan")) {
                        db.update(entry.id, entry.accountId, "Uncategorized", false, true, entry.paisa, true, loanId, "NPR");
                    }
                }
            }
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                scenario.onActivity(activity -> {
                    View root = activity.getWindow().getDecorView();
                    clickDescription(root, "Transactions");
                    assertNull(findText(root, "INCLUDED MOVEMENT"));
                    View all = find(root, "Transactions category: All, selected", true, false);
                    View loan = find(root, "Transactions category: Loan", true, false);
                    View income = find(root, "Transactions category: Income", true, false);
                    View expense = find(root, "Transactions category: Expense", true, false);
                    View uncategorized = find(root, "Transactions category: Uncategorized", true, false);
                    assertTrue(find(root, "Transactions date range", true, false) instanceof Spinner);
                    assertSame(all.getParent(), loan.getParent());
                    assertSame(all.getParent(), income.getParent());
                    assertSame(all.getParent(), expense.getParent());
                    assertSame(all.getParent(), uncategorized.getParent());
                    assertNull(((Button) all).getCompoundDrawablesRelative()[0]);
                    for (View tab : new View[]{loan, income, expense, uncategorized}) {
                        assertNotNull(((Button) tab).getCompoundDrawablesRelative()[0]);
                    }
                    clickDescription(root, "Transactions category: Loan");
                    assertNotNull(findText(root, identifier + "loan"));
                    assertNull(findText(root, identifier + "expense"));
                    clickDescription(root, "Transactions category: Income");
                    assertNotNull(findText(root, identifier + "income"));
                    assertNotNull(findText(root, identifier + "uncategorized"));
                    assertNull(findText(root, identifier + "loan"));
                    clickDescription(root, "Transactions category: Expense");
                    assertNotNull(findText(root, identifier + "expense"));
                    assertNull(findText(root, identifier + "loan"));
                    clickDescription(root, "Transactions category: Uncategorized");
                    assertNotNull(findText(root, identifier + "loan"));
                    assertNotNull(findText(root, identifier + "uncategorized"));
                    assertNull(findText(root, identifier + "income"));
                    clickDescription(root, "Home");
                    assertNotNull(findText(root, "NET INCOME"));
                });
            }
        } finally {
            try (LedgerDatabase db = new LedgerDatabase(context)) {
                if (accountId > 0) {
                    db.getWritableDatabase().delete("transactions", "account_id = ?",
                            new String[]{Long.toString(accountId)});
                    db.getWritableDatabase().delete("accounts", "id = ?",
                            new String[]{Long.toString(accountId)});
                }
                if (loanId > 0) db.getWritableDatabase().delete("loan_accounts", "id = ?",
                        new String[]{Long.toString(loanId)});
                db.saveCategoryRules(originalDeposit, originalWithdrawal);
            }
        }
    }

    private static void selectRange(View root, int position) {
        View view = find(root, "Transactions date range", true, false);
        assertTrue(view instanceof Spinner);
        ((Spinner) view).setSelection(position);
    }

    private static void selectDashboardRange(View root, int position) {
        View view = find(root, "Dashboard date range", true, false);
        assertTrue(view instanceof Spinner);
        ((Spinner) view).setSelection(position);
    }

    private static void clickDescription(View root, String description) {
        View view = find(root, description, true, false);
        assertNotNull(view);
        assertTrue(view.performClick());
    }

    private static void clickPrefix(View root, String prefix) {
        View view = find(root, prefix, false, true);
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static void clickExact(View root, String text) {
        View view = findText(root, text);
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    private static View findText(View root, String text) { return find(root, text, false, false); }

    private static View find(View view, String text, boolean description, boolean prefix) {
        CharSequence value = description ? view.getContentDescription() :
                view instanceof TextView ? ((TextView) view).getText() : null;
        if (value != null && (prefix ? value.toString().startsWith(text) : text.contentEquals(value))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), text, description, prefix);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo nodeByText(UiAutomation automation, String text) throws Exception {
        for (int attempt = 0; attempt < 20; attempt++) {
            automation.waitForIdle(100, 5000);
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(text)) {
                    if (text.equalsIgnoreCase(node.getText() == null ? "" : node.getText().toString())) return node;
                }
            }
            Thread.sleep(100);
        }
        return null;
    }

    private static AccessibilityNodeInfo nodeByDescription(AccessibilityNodeInfo node, String description) {
        if (node == null) return null;
        if (description.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo match = nodeByDescription(node.getChild(i), description);
            if (match != null) return match;
        }
        return null;
    }

    private static void scrollDialogTo(UiAutomation automation, String description) throws Exception {
        for (int attempt = 0; attempt < 8; attempt++) {
            automation.waitForIdle(100, 5000);
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            AccessibilityNodeInfo target = nodeByDescription(root, description);
            if (target != null && target.isVisibleToUser()) return;
            AccessibilityNodeInfo scroll = scrollableNode(root);
            if (scroll == null || !scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break;
        }
        fail("Could not find " + description);
    }

    private static AccessibilityNodeInfo scrollableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo result = scrollableNode(node.getChild(i));
            if (result != null) return result;
        }
        return null;
    }

    private static void clickNode(AccessibilityNodeInfo node) {
        assertNotNull(node);
        while (node != null && !node.isClickable()) node = node.getParent();
        assertNotNull(node);
        assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK));
    }

    private static void setDialogText(UiAutomation automation, String description, String value) throws Exception {
        AccessibilityNodeInfo input = null;
        for (int attempt = 0; attempt < 20 && input == null; attempt++) {
            input = nodeByDescription(automation.getRootInActiveWindow(), description);
            if (input == null) Thread.sleep(100);
        }
        assertNotNull(description, input);
        android.os.Bundle arguments = new android.os.Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments));
    }
}
