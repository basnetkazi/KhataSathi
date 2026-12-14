package com.example.smsledger;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LedgerDatabaseTest {
    private Context context;
    private String name;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        name = "test-ledger-" + UUID.randomUUID() + ".db";
    }

    @After public void tearDown() {
        context.deleteDatabase(name);
        context.deleteDatabase(name + "-target");
        context.deleteSharedPreferences(name + "-prefs");
        context.deleteSharedPreferences(name + "-settings");
        context.deleteSharedPreferences(name + "-appearance");
        context.deleteSharedPreferences(name + "-local_account");
    }

    private Context isolatedPreferences() {
        return new ContextWrapper(context) {
            @Override public SharedPreferences getSharedPreferences(String ignored, int mode) {
                return super.getSharedPreferences(name + "-prefs", mode);
            }

        };
    }

    private void removeNewTransactionColumns(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE transactions DROP COLUMN user_remark");
        db.execSQL("ALTER TABLE transactions DROP COLUMN loan_color");
        db.execSQL("ALTER TABLE loan_accounts DROP COLUMN color");
    }

    @Test public void resetClearsLedgerAndRestoresDefaultsIncludingSettledLoans() {
        Context isolated = isolatedPreferences();
        SharedPreferences preferences = isolated.getSharedPreferences("settings", Context.MODE_PRIVATE);
        assertTrue(preferences.edit().putBoolean("automatic", true)
                .putLong("unresolved_sms_skipped", 3).commit());
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long account = database.createAccount("Savings", "bank", "1234");
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 1, "Your 1234 was deposited NPR 100");
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, account, "Custom", true, true, entry.paisa, true, loan);
            database.saveLoanAdjustment(null, loan, true, 1000, "USD", "Cash");
            database.setLoanSettled(loan, true);
            database.setNepaliDates(false);
            database.setShowDashboardUsd(false);
            database.setTransactionHandling(TransactionHandling.HIDDEN);
            database.saveCategoryRules(new CategoryRule(true, "NPR", 0, 10000, "Salary"), null);
            LedgerReset.reset(isolated, database);
            assertTrue(database.entries().isEmpty());
            assertTrue(database.accounts().isEmpty());
            assertTrue(database.loans().isEmpty());
            assertTrue(database.loanAdjustments().isEmpty());
            assertTrue(database.useNepaliDates());
            assertTrue(database.showDashboardUsd());
            assertEquals(TransactionHandling.RECORDS_ONLY, database.transactionHandling());
            assertNull(database.categoryRule(true));
            assertEquals(new java.util.HashSet<>(CategoryChoices.defaults(true)),
                    new java.util.HashSet<>(database.categories(true)));
            assertEquals(new java.util.HashSet<>(CategoryChoices.defaults(false)),
                    new java.util.HashSet<>(database.categories(false)));
            assertTrue(preferences.getAll().isEmpty());
        }
        try (LedgerDatabase reopened = new LedgerDatabase(context, name)) {
            assertTrue(reopened.entries().isEmpty());
            assertTrue(reopened.useNepaliDates());
        }
    }

    @Test public void failedResetRollsBackLedgerAndDisablesAutomaticSms() {
        Context isolated = isolatedPreferences();
        SharedPreferences preferences = isolated.getSharedPreferences("settings", Context.MODE_PRIVATE);
        assertTrue(preferences.edit().putBoolean("automatic", true).commit());
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit NPR 100");
            database.getWritableDatabase().execSQL("CREATE TRIGGER block_reset BEFORE DELETE ON transactions " +
                    "BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            try {
                LedgerReset.reset(isolated, database);
                fail("Reset must report database failures");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Automatic SMS was turned off"));
            }
            assertEquals(1, database.entries().size());
            assertFalse(preferences.getBoolean("automatic", true));
        }
    }

    @Test public void appResetRemovesLoginAndAppearanceOnlyAfterLedgerReset() {
        Context isolated = new ContextWrapper(context) {
            @Override public SharedPreferences getSharedPreferences(String key, int mode) {
                return super.getSharedPreferences(name + "-" + key, mode);
            }
        };
        LocalAccount account = new LocalAccount(isolated);
        account.create("ResetUser", "correct password".toCharArray());
        account.setBiometricEnabled(true);
        account.setLockMode("none");
        AppTheme.setMode(isolated, "dark");
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit NPR 100");
            database.getWritableDatabase().execSQL("CREATE TRIGGER block_reset BEFORE DELETE ON transactions " +
                    "BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            try {
                LedgerReset.resetApp(isolated, database);
                fail("A failed ledger reset must keep the login");
            } catch (IllegalStateException expected) {
                assertTrue(account.verify("ResetUser", "correct password".toCharArray()));
                assertEquals("dark", AppTheme.mode(isolated));
                assertEquals(1, database.entries().size());
            }
            database.getWritableDatabase().execSQL("DROP TRIGGER block_reset");
            LocalAccount.unlock();
            LedgerReset.resetApp(isolated, database);
            assertTrue(database.entries().isEmpty());
            assertFalse(account.exists());
            assertFalse(account.canResumeSession());
            assertFalse(account.biometricEnabled());
            assertFalse(LocalAccount.isUnlocked());
            assertEquals("system", AppTheme.mode(isolated));
            account.create("NewUser", "new password".toCharArray());
            assertTrue(account.verify("NewUser", "new password".toCharArray()));
        } finally {
            LocalAccount.lock();
        }
    }

    @Test public void importedTransactionsDefaultToIncludedButUnclearOnesNeedReview() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 1, "Deposit NPR 100"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 2, "Withdrawal USD 25"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 3, "Deposit and withdrawal NPR 10"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 4, "Deposit NPR 10 balance NPR 20"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 5, "Deposit $15"));
            java.util.List<LedgerDatabase.Entry> entries = database.entries();
            assertTrue(entries.get(0).included);
            assertTrue(entries.get(1).included);
            assertTrue(entries.get(2).included);
            assertFalse(entries.get(0).readyForTotals());
            assertFalse(entries.get(1).readyForTotals());
            assertFalse(entries.get(2).readyForTotals());
            assertTrue(entries.get(3).included);
            assertEquals("100.00", LedgerTotals.format(LedgerTotals.forCurrency(entries, "NPR").income()));
            assertEquals("25.00", LedgerTotals.format(LedgerTotals.forCurrency(entries, "USD").expenses()));
            LedgerDatabase.Entry deposit = entries.get(4);
            assertTrue(deposit.included);
            database.update(deposit.id, deposit.accountId, deposit.category, deposit.deposit,
                    deposit.directionKnown, deposit.paisa, false, deposit.loanId, deposit.currency);
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE,
                    database.insert("bank", 1, "Deposit NPR 100"));
            assertFalse(database.entries().get(4).included);
        }
    }

    @Test public void transactionHandlingCountsWithoutChangingMarksAndProtectsSettledLoans() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long now = java.time.LocalDate.now().atTime(12, 0)
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            long loan = database.createLoan("Friend", true);
            database.insert("bank", now, "Deposit NPR 100");
            database.insert("bank", now + 1, "Withdrawal NPR 30");
            database.insert("bank", now + 2, "Deposit $50");
            LedgerDatabase.Entry income = at(database, now);
            LedgerDatabase.Entry withdrawal = at(database, now + 1);
            LedgerDatabase.Entry unclear = at(database, now + 2);
            database.setTransactionIncluded(income.id, false);
            database.update(withdrawal.id, withdrawal.accountId, withdrawal.category, false, true,
                    withdrawal.paisa, false, loan, "NPR");
            database.setTransactionIncluded(unclear.id, false);

            assertEquals(TransactionHandling.RECORDS_ONLY, database.transactionHandling());
            assertEquals("0.00", LedgerTotals.format(LedgerTotals.forCurrency(database.entries(), "NPR").income()));
            database.setTransactionHandling(TransactionHandling.HIDDEN);
            assertEquals("0.00", LedgerTotals.format(LedgerTotals.forCurrency(database.entries(), "NPR").income()));
            database.setTransactionHandling(TransactionHandling.COUNT);
            java.util.List<LedgerDatabase.Entry> records = database.entries();
            assertFalse(at(database, now).included);
            assertTrue(at(database, now).countsForTotals);
            assertEquals("100.00", LedgerTotals.format(LedgerTotals.forCurrency(records, "NPR").income()));
            assertEquals("0.00", LedgerTotals.format(LedgerTotals.forCurrency(records, "USD").income()));
            assertEquals("100.00", LedgerTotals.format(CategoryBreakdown.from(records, true, "NPR").total));
            MonthlyActivity history = MonthlyActivity.forDate(java.time.LocalDate.now(), false);
            history.addAll(records, java.time.ZoneId.systemDefault());
            assertEquals("100.00", LedgerTotals.format(history.months.get(5).npr.income()));
            LoanOverview overview = LoanOverview.from(database.loans(), records, database.loanAdjustments());
            assertEquals("30.00", LedgerTotals.format(overview.npr.lent));

            database.setLoanSettled(loan, true);
            try {
                database.setTransactionHandling(TransactionHandling.RECORDS_ONLY);
                fail("A settled loan's counted transactions must not change");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Reopen"));
            }
            assertEquals(TransactionHandling.COUNT, database.transactionHandling());
            database.setLoanSettled(loan, false);
            database.setTransactionHandling(TransactionHandling.RECORDS_ONLY);
            assertFalse(at(database, now).included);
            assertFalse(at(database, now).countsForTotals);
            database.setLoanSettled(loan, true);
            try {
                database.setTransactionHandling(TransactionHandling.COUNT);
                fail("A settled loan's uncounted transactions must not change");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Reopen"));
            }
            assertEquals(TransactionHandling.RECORDS_ONLY, database.transactionHandling());
        }
    }

    @Test public void transactionHandlingMigrationAndBackupPreserveOrDefaultPreference() throws Exception {
        try (LedgerDatabase initial = new LedgerDatabase(context, name)) {
            initial.insert("bank", 1, "Deposit NPR 100");
            initial.setTransactionIncluded(initial.entries().get(0).id, false);
            SQLiteDatabase db = initial.getWritableDatabase();
            db.delete("app_settings", "key = ?", new String[]{"transaction_handling"});
            removeNewTransactionColumns(db);
            db.setVersion(14);
        }
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            assertEquals(TransactionHandling.RECORDS_ONLY, source.transactionHandling());
            assertFalse(source.entries().get(0).included);
            source.setTransactionHandling(TransactionHandling.COUNT);
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals(TransactionHandling.COUNT, target.transactionHandling());
            assertFalse(target.entries().get(0).included);
            assertTrue(target.entries().get(0).countsForTotals);

            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 9);
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals(TransactionHandling.RECORDS_ONLY, target.transactionHandling());
            assertFalse(target.entries().get(0).countsForTotals);

            JSONObject invalid = new JSONObject(backup.toString("UTF-8"));
            org.json.JSONArray settings = invalid.getJSONArray("app_settings");
            for (int i = 0; i < settings.length(); i++) {
                if ("transaction_handling".equals(settings.getJSONObject(i).getString("key"))) {
                    settings.getJSONObject(i).put("value", "INVALID");
                }
            }
            try {
                LedgerBackup.restore(target, new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid preference must reject the backup");
            } catch (java.io.IOException expected) {
                assertEquals(TransactionHandling.RECORDS_ONLY, target.transactionHandling());
            }
        }
    }

    private LedgerDatabase.Entry at(LedgerDatabase database, long timestamp) {
        for (LedgerDatabase.Entry entry : database.entries()) {
            if (entry.timestamp == timestamp) return entry;
        }
        throw new AssertionError("Missing transaction at " + timestamp);
    }

    @Test public void importRulesMatchInclusiveBoundsDirectionAndCurrencyWithoutChangingExistingEntries() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit NPR 10");
            database.saveCategoryRules(new CategoryRule(true, "NPR", 1000, 2000, "Gift"),
                    new CategoryRule(false, "USD", 0, 500, "Bills & utilities"));
            database.insert("bank", 2, "Deposit NPR 10");
            database.insert("bank", 3, "Deposit NPR 20");
            database.insert("bank", 4, "Deposit NPR 20.01");
            database.insert("bank", 5, "Deposit USD 10");
            database.insert("bank", 6, "Withdrawal USD 5");
            database.insert("bank", 7, "Withdrawal USD 5.01");
            database.insert("bank", 8, "Withdrawal NPR 1");
            database.insert("bank", 9, "Deposit and withdrawal NPR 10");
            database.insert("bank", 10, "Deposit $10");
            database.insert("bank", 11, "Deposit NPR 10 balance NPR 20");
            assertEquals("Uncategorized", at(database, 1).category);
            assertEquals("Gift", at(database, 2).category);
            assertEquals("Gift", at(database, 3).category);
            for (long timestamp : new long[]{4, 5, 7, 8, 9, 10, 11}) {
                assertEquals("Uncategorized", at(database, timestamp).category);
            }
            assertEquals("Bills & utilities", at(database, 6).category);
            LedgerDatabase.Entry edited = at(database, 2);
            database.update(edited.id, edited.accountId, "Salary", edited.deposit, edited.directionKnown,
                    edited.paisa, edited.included, edited.loanId, edited.currency);
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, database.insert("bank", 2, "Deposit NPR 10"));
            assertEquals("Salary", at(database, 2).category);
        }
    }

    @Test public void changedRulesRecategorizeOnlyMatchingExistingRecords() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            CategoryRule oldDeposit = new CategoryRule(true, "NPR", 1000, 2000, "Gift");
            CategoryRule withdrawal = new CategoryRule(false, "USD", 0, 500, "Food & dining");
            database.saveCategoryRules(oldDeposit, withdrawal);
            database.insert("bank", 1, "Deposit NPR 10");
            database.insert("bank", 2, "Deposit NPR 12");
            database.insert("bank", 3, "Deposit NPR 20");
            database.insert("bank", 4, "Deposit NPR 20.01");
            database.insert("bank", 5, "Deposit USD 12");
            database.insert("bank", 6, "Withdrawal USD 5");
            database.insert("bank", 7, "Deposit and withdrawal NPR 15");
            database.insert("bank", 8, "Deposit $15");
            database.insert("bank", 9, "Deposit NPR 15 balance NPR 20");
            database.addCategory("Manual", false);
            LedgerDatabase.Entry manual = at(database, 6);
            database.update(manual.id, manual.accountId, "Manual", false, true,
                    manual.paisa, true, null, "USD");
            long loan = database.createLoan("Friend", true);
            LedgerDatabase.Entry linked = at(database, 3);
            database.update(linked.id, linked.accountId, linked.category, true, true,
                    linked.paisa, false, loan, "NPR");
            database.setLoanSettled(loan, true);

            CategoryRule changed = new CategoryRule(true, "NPR", 1200, 2000, "Salary");
            assertTrue(database.hasChangedEnabledCategoryRules(changed, withdrawal));
            try {
                database.saveCategoryRulesAndApply(changed, withdrawal, false);
                fail("Changed rules must not recategorize without confirmation");
            } catch (IllegalStateException expected) {
                assertEquals("Gift", at(database, 2).category);
                assertTrue(oldDeposit.sameAs(database.categoryRule(true)));
            }
            assertEquals(2, database.saveCategoryRulesAndApply(changed, withdrawal));
            assertEquals("Gift", at(database, 1).category);
            assertEquals("Salary", at(database, 2).category);
            assertEquals("Salary", at(database, 3).category);
            assertFalse(at(database, 3).included);
            assertEquals(Long.valueOf(loan), at(database, 3).loanId);
            for (long timestamp : new long[]{4, 5, 7, 8, 9}) {
                assertEquals("Uncategorized", at(database, timestamp).category);
            }
            assertEquals("Manual", at(database, 6).category);
            assertFalse(database.hasChangedEnabledCategoryRules(changed, withdrawal));
            LedgerDatabase.Entry edited = at(database, 2);
            database.update(edited.id, edited.accountId, "Gift", true, true,
                    edited.paisa, true, null, "NPR");
            assertEquals(0, database.saveCategoryRulesAndApply(changed, withdrawal));
            assertEquals("Gift", at(database, 2).category);
            assertEquals(0, database.saveCategoryRulesAndApply(null, withdrawal));
            assertEquals("Salary", at(database, 3).category);
            database.saveCategoryRulesAndApply(changed, withdrawal);
            database.insert("bank", 10, "Deposit NPR 12");
            assertEquals("Salary", at(database, 10).category);
            CategoryRule changedWithdrawal = new CategoryRule(false, "USD", 0, 500, "Bills & utilities");
            assertEquals(1, database.saveCategoryRulesAndApply(changed, changedWithdrawal));
            assertEquals("Bills & utilities", at(database, 6).category);
            assertEquals("Salary", at(database, 10).category);
        }
    }

    @Test public void recategorizationAndRuleSaveRollBackTogetherOnFailure() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit NPR 10");
            database.insert("bank", 2, "Withdrawal USD 5");
            database.getWritableDatabase().execSQL(
                    "CREATE TRIGGER reject_rule_update BEFORE UPDATE OF category ON transactions " +
                            "WHEN NEW.category = 'Food & dining' BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            try {
                database.saveCategoryRulesAndApply(new CategoryRule(true, "NPR", 0, 1000, "Gift"),
                        new CategoryRule(false, "USD", 0, 500, "Food & dining"));
                fail("A failed recategorization must roll back both rules and all transaction updates");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertNull(database.categoryRule(true));
                assertNull(database.categoryRule(false));
                assertEquals("Uncategorized", at(database, 1).category);
                assertEquals("Uncategorized", at(database, 2).category);
            }
        }
    }

    @Test public void rulesFollowCategoryChangesAndSaveAtomically() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.saveCategoryRules(new CategoryRule(true, "NPR", 0, 1000, "Gift"),
                    new CategoryRule(false, "USD", 0, 500, "Bills & utilities"));
            database.renameCategory("Gift", "Presents", true);
            assertEquals("Presents", database.categoryRule(true).category);
            try {
                database.saveCategoryRules(new CategoryRule(true, "NPR", 0, 1000, "Salary"),
                        new CategoryRule(false, "USD", 0, 500, "Missing category"));
                fail("Invalid rule must not replace either saved rule");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals("Presents", database.categoryRule(true).category);
                assertEquals("Bills & utilities", database.categoryRule(false).category);
            }
            database.deleteCategory("Presents", true);
            assertNull(database.categoryRule(true));
            assertNotNull(database.categoryRule(false));
        }
    }

    @Test public void categoryColorsFollowDirectionRenameDeletionAndBackup() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase restored = new LedgerDatabase(context, name + "-target")) {
            Integer blue = CategoryColors.VALUES[6];
            Integer red = CategoryColors.VALUES[1];
            source.addCategory("Shared", true, blue);
            source.addCategory("Shared", false, red);
            source.insert("bank", 1, "Deposit NPR 10");
            source.insert("bank", 2, "Withdrawal NPR 10");
            for (LedgerDatabase.Entry entry : source.entries()) {
                source.update(entry.id, entry.accountId, "Shared", entry.deposit, true,
                        entry.paisa, true, null, "NPR");
            }
            assertEquals(blue, at(source, 1).categoryColor);
            assertEquals(red, at(source, 2).categoryColor);
            source.renameCategory("Shared", "Renamed", true);
            assertEquals("Renamed", at(source, 1).category);
            assertEquals(blue, at(source, 1).categoryColor);
            source.setCategoryColor("Renamed", true, null);
            assertNull(at(source, 1).categoryColor);
            source.setCategoryColor("Renamed", true, blue);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            LedgerBackup.write(source, output);
            LedgerBackup.restore(restored, new ByteArrayInputStream(output.toByteArray()));
            assertEquals(blue, at(restored, 1).categoryColor);
            assertEquals(red, at(restored, 2).categoryColor);
            JSONObject invalid = new JSONObject(output.toString("UTF-8"));
            invalid.getJSONArray("categories").getJSONObject(0).put("color", 123);
            try {
                LedgerBackup.restore(restored,
                        new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid color must reject the backup");
            } catch (java.io.IOException expected) {
                assertEquals(blue, at(restored, 1).categoryColor);
            }
            JSONObject legacy = new JSONObject(output.toString("UTF-8"));
            legacy.put("version", 6);
            LedgerBackup.restore(restored, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertNull(at(restored, 1).categoryColor);
            assertNull(at(restored, 2).categoryColor);
            source.deleteCategory("Renamed", true);
            assertEquals("Uncategorized", at(source, 1).category);
            assertNull(at(source, 1).categoryColor);
            assertEquals(red, at(source, 2).categoryColor);
        }
    }

    @Test public void migrationFromVersionElevenKeepsCategoriesAndRulesWithoutColor() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            db.saveCategoryRules(new CategoryRule(true, "NPR", 0, 1000, "Gift"), null);
            db.insert("bank", 1, "Deposit NPR 10");
            android.database.sqlite.SQLiteDatabase old = db.getWritableDatabase();
            old.execSQL("DROP TABLE loan_adjustments");
            old.execSQL("ALTER TABLE categories DROP COLUMN color");
            removeNewTransactionColumns(old);
            old.setVersion(11);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertEquals("Gift", upgraded.categoryRule(true).category);
            assertEquals("Gift", upgraded.entries().get(0).category);
            assertNull(upgraded.entries().get(0).categoryColor);
            upgraded.setCategoryColor("Gift", true, CategoryColors.VALUES[6]);
            assertEquals(CategoryColors.VALUES[6], upgraded.entries().get(0).categoryColor);
        }
    }

    @Test public void ruleBackupRestoresAndLegacyBackupClearsRules() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            source.saveCategoryRules(new CategoryRule(true, "NPR", 100, 5000, "Gift"),
                    new CategoryRule(false, "USD", 0, 1000, "Food & dining"));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            LedgerBackup.write(source, output);
            LedgerBackup.restore(target, new ByteArrayInputStream(output.toByteArray()));
            assertEquals("Gift", target.categoryRule(true).category);
            assertEquals(100, target.categoryRule(true).minimum);
            assertEquals(5000, target.categoryRule(true).maximum);
            assertEquals("USD", target.categoryRule(false).currency);
            JSONObject legacy = new JSONObject(output.toString("UTF-8"));
            legacy.put("version", 5);
            legacy.remove("category_rules");
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertNull(target.categoryRule(true));
            assertNull(target.categoryRule(false));
        }
    }

    @Test public void uncategorizedFilterCombinesCaseInsensitiveCategoryAndDateRange() {
        java.time.ZoneId zone = java.time.ZoneId.of("UTC");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 3, 8);
        long start = day.atStartOfDay(zone).toInstant().toEpochMilli();
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", start - 1, "Deposit NPR 1");
            database.insert("bank", start, "Deposit NPR 2");
            database.insert("bank", start + 1, "Deposit NPR 3");
            LedgerDatabase.Entry categorized = at(database, start + 1);
            database.update(categorized.id, categorized.accountId, "Gift", true, true,
                    categorized.paisa, true, null, "NPR");
            database.getWritableDatabase().execSQL(
                    "UPDATE transactions SET category = 'uncategorized' WHERE received_at = ?", new Object[]{start});
            java.util.List<LedgerDatabase.Entry> rows = database.entries(new DashboardRange(day, day), zone,
                    LedgerDatabase.RecordFilter.UNCATEGORIZED);
            assertEquals(1, rows.size());
            assertEquals(start, rows.get(0).timestamp);
            assertEquals(2, database.entries(new DashboardRange(day, day), zone).size());
        }
    }

    @Test public void recordFiltersDistinguishLoansDirectionAndUncategorizedWithinDateRange() {
        java.time.ZoneId zone = java.time.ZoneId.of("UTC");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 3, 8);
        long start = day.atStartOfDay(zone).toInstant().toEpochMilli();
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long loan = database.createLoan("Friend", true);
            database.insert("bank", start - 1, "Deposit NPR 1");
            database.insert("bank", start, "Deposit NPR 2");
            database.insert("bank", start + 1, "Withdrawal NPR 3");
            database.insert("bank", start + 2, "Deposit NPR 4");
            database.insert("bank", start + 3, "Withdrawal NPR 5");
            database.insert("bank", start + 4, "Deposit NPR 6");
            database.insert("bank", start + 5, "Deposit and withdrawal NPR 7");
            for (long offset : new long[]{0, 1, 2, 3}) {
                LedgerDatabase.Entry entry = at(database, start + offset);
                boolean deposit = offset == 0 || offset == 2;
                String category = offset == 3 ? "Uncategorized" : deposit ? "Salary" : "Food & dining";
                database.update(entry.id, entry.accountId, category, deposit, true, entry.paisa,
                        offset != 1, offset >= 2 ? loan : null, "NPR");
            }
            DashboardRange range = new DashboardRange(day, day);
            assertFilterTimestamps(database, range, zone, LedgerDatabase.RecordFilter.ALL,
                    start + 5, start + 4, start + 3, start + 2, start + 1, start);
            assertFilterTimestamps(database, range, zone, LedgerDatabase.RecordFilter.LOAN, start + 3, start + 2);
            assertFilterTimestamps(database, range, zone, LedgerDatabase.RecordFilter.INCOME, start + 4, start);
            assertFilterTimestamps(database, range, zone, LedgerDatabase.RecordFilter.EXPENSE, start + 1);
            assertFilterTimestamps(database, range, zone, LedgerDatabase.RecordFilter.UNCATEGORIZED,
                    start + 5, start + 4, start + 3);
            assertEquals(7, database.entries().size());
        }
    }

    private void assertFilterTimestamps(LedgerDatabase db, DashboardRange range, java.time.ZoneId zone,
                                        LedgerDatabase.RecordFilter filter, long... expected) {
        java.util.List<LedgerDatabase.Entry> entries = db.entries(range, zone, filter);
        assertEquals(expected.length, entries.size());
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], entries.get(i).timestamp);
    }

    @Test public void dateRangeQueryUsesLocalDayBoundariesAndIndex() {
        java.time.ZoneId zone = java.time.ZoneId.of("America/New_York");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 3, 8);
        long start = day.atStartOfDay(zone).toInstant().toEpochMilli();
        long end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", start - 1, "Deposit NPR 1");
            database.insert("bank", start, "Deposit NPR 2");
            database.insert("bank", end - 1, "Deposit NPR 3");
            database.insert("bank", end, "Deposit NPR 4");
            java.util.List<LedgerDatabase.Entry> rows =
                    database.entries(new DashboardRange(day, day), zone);
            assertEquals(2, rows.size());
            assertEquals(end - 1, rows.get(0).timestamp);
            assertEquals(start, rows.get(1).timestamp);
            try (android.database.Cursor plan = database.getReadableDatabase().rawQuery(
                    "EXPLAIN QUERY PLAN SELECT id FROM transactions WHERE received_at >= ? " +
                            "AND received_at < ? ORDER BY received_at DESC, id DESC",
                    new String[]{Long.toString(start), Long.toString(end)})) {
                assertTrue(plan.moveToFirst());
                assertTrue(plan.getString(3).contains("transactions_received_at"));
            }
        }
    }

    @Test public void importsAbbreviatedTransactionsWithReviewWhenCurrencyIsMissing() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Account #1234 Cr by NPR 100 Balance NPR 500");
            database.insert("bank", 2, "Account #1234 Dr by 20 Balance NPR 480");
            java.util.List<LedgerDatabase.Entry> entries = database.entries();
            assertEquals(2, entries.size());
            assertTrue(entries.get(0).included);
            assertFalse(entries.get(0).readyForTotals());
            assertEquals(2000, entries.get(0).paisa);
            assertEquals("UNKNOWN", entries.get(0).currency);
            assertTrue(entries.get(1).readyForTotals());
            assertEquals(10000, entries.get(1).paisa);
            assertEquals("100.00", LedgerTotals.format(LedgerTotals.forCurrency(entries, "NPR").income()));
            assertEquals("0.00", LedgerTotals.format(LedgerTotals.forCurrency(entries, "NPR").expenses()));
        }
    }

    @Test public void importsCreditedAndDebitedWithCorrectInclusion() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 1, "Your account 1234 was credited NPR 100"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 2, "Your account 1234 was debited NPR 50"));
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 3, "Your account 1234 was credited and debited NPR 20"));
            java.util.List<LedgerDatabase.Entry> entries = database.entries();
            assertFalse(entries.get(0).directionKnown);
            assertTrue(entries.get(0).included);
            assertFalse(entries.get(0).readyForTotals());
            assertFalse(entries.get(1).deposit);
            assertTrue(entries.get(1).included);
            assertTrue(entries.get(2).deposit);
            assertTrue(entries.get(2).included);
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE,
                    database.insert("bank", 1, "Your account 1234 was credited NPR 100"));
        }
    }

    @Test public void importedAccountsDefaultToBankButPreserveUserTypeChanges() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("sender", 1, "Your 1234 was deposited NPR 100");
            LedgerDatabase.Account account = database.accounts().get(0);
            assertEquals("bank", account.kind);
            database.updateAccount(account.id, "Wallet", "wallet", account.identifier, true);
            database.insert("sender", 2, "Your 1234 was debited NPR 50");
            assertEquals("wallet", database.accounts().get(0).kind);
            database.insert("sender", 3, "Your 5678 was deposited NPR 10");
            assertEquals(2, database.accounts().size());
            for (LedgerDatabase.Account profile : database.accounts()) {
                if ("5678".equals(profile.identifier)) assertEquals("bank", profile.kind);
            }
        }
    }

    @Test public void maskedAccountVariantsImportToOneProfile() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 1, "Your 1##56789 was deposited NPR 100"));
            long accountId = database.accounts().get(0).id;
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 2, "1###6789 Dr by NPR 50"));
            assertEquals(1, database.accounts().size());
            assertEquals(java.util.Arrays.asList("1##56789", "1###6789"),
                    database.accounts().get(0).identifiers);
            assertEquals(2, database.entries().size());
            assertEquals(Long.valueOf(accountId), database.entries().get(0).accountId);
            assertEquals(Long.valueOf(accountId), database.entries().get(1).accountId);
            database.updateAccount(accountId, "Savings", "bank", "1##56789", false);
            assertEquals(LedgerDatabase.ImportResult.DISABLED,
                    database.insert("bank", 3, "Your 1###6789 was credited NPR 20"));
            assertEquals(2, database.entries().size());
        }
    }

    @Test public void mergedIdentifiersCanBeSplitWithoutChangingTransactionDetails() throws Exception {
        try (LedgerDatabase database = new LedgerDatabase(context, name);
             LedgerDatabase restored = new LedgerDatabase(context, name + "-target")) {
            long first = database.createAccount("First", "bank", "1##56789");
            long second = database.createAccount("Second", "bank", "1###6789");
            database.insert("bank", 1, "Your 1##56789 was deposited NPR 100");
            database.insert("bank", 2, "Your 1###6789 was debited NPR 50");
            LedgerDatabase.Entry other = database.entries().get(0);
            long loan = database.createLoan("Friend", true);
            database.update(other.id, second, "Gift", false, true, other.paisa, false, loan, other.currency);
            database.setLoanSettled(loan, true);
            database.mergeAccounts(first, second);
            assertEquals(1, database.accounts().size());
            assertEquals(java.util.Arrays.asList("1##56789", "1###6789"), database.accounts().get(0).identifiers);
            assertEquals(Long.valueOf(first), database.entries().get(0).accountId);
            assertFalse(database.entries().get(0).included);
            assertEquals(Long.valueOf(loan), database.entries().get(0).loanId);

            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(database, backup);
            LedgerBackup.restore(restored, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals(database.accounts().get(0).identifiers, restored.accounts().get(0).identifiers);
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 4);
            legacy.remove("account_identifiers");
            LedgerBackup.restore(restored, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals(database.accounts().get(0).identifiers, restored.accounts().get(0).identifiers);

            long separated = database.separateAccountIdentifier(first, "1###6789");
            assertEquals(2, database.accounts().size());
            LedgerDatabase.Entry split = database.entries().get(0);
            assertEquals(Long.valueOf(separated), split.accountId);
            assertEquals("Gift", split.category);
            assertFalse(split.included);
            assertEquals(Long.valueOf(loan), split.loanId);
            assertEquals(Long.valueOf(first), database.entries().get(1).accountId);
            database.updateAccount(first, "First", "bank", "1##56789", false);
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 3, "Your 1###6789 was debited NPR 20"));
            assertEquals(Long.valueOf(separated), database.entries().get(0).accountId);
        }
    }

    @Test public void migrationRecoversObservedMaskedIdentifiers() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            db.insert("bank", 1, "Your 1##56789 was deposited NPR 100");
            db.insert("bank", 2, "Your 1###6789 was debited NPR 50");
            SQLiteDatabase old = db.getWritableDatabase();
            old.execSQL("DROP TABLE loan_adjustments");
            old.execSQL("DROP TRIGGER identifier_not_primary");
            old.execSQL("DROP TRIGGER identifier_requires_primary");
            old.execSQL("DROP TRIGGER primary_not_identifier_insert");
            old.execSQL("DROP TRIGGER primary_not_identifier_update");
            old.execSQL("DROP TRIGGER primary_required_for_identifiers");
            old.execSQL("DROP TABLE account_identifiers");
            old.execSQL("DROP TABLE category_rules");
            old.execSQL("ALTER TABLE categories DROP COLUMN color");
            removeNewTransactionColumns(old);
            old.setVersion(8);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertEquals(java.util.Arrays.asList("1##56789", "1###6789"),
                    upgraded.accounts().get(0).identifiers);
        }
    }

    @Test public void migrationPromotesAnIdentifierWhenPrimaryWasRemoved() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            db.insert("bank", 1, "Your 1##56789 was deposited NPR 100");
            db.insert("bank", 2, "Your 1###6789 was debited NPR 50");
            SQLiteDatabase old = db.getWritableDatabase();
            old.execSQL("DROP TABLE loan_adjustments");
            old.execSQL("DROP TRIGGER identifier_requires_primary");
            old.execSQL("DROP TRIGGER primary_required_for_identifiers");
            old.execSQL("UPDATE accounts SET sms_identifier = NULL");
            old.execSQL("DROP TABLE category_rules");
            old.execSQL("ALTER TABLE categories DROP COLUMN color");
            removeNewTransactionColumns(old);
            old.setVersion(9);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertEquals("1###6789", upgraded.accounts().get(0).identifier);
            assertEquals(1, upgraded.accounts().get(0).identifiers.size());
            assertEquals(2, upgraded.entries().size());
        }
    }

    @Test public void migrationFromVersionTenPreservesRecordsAndStartsWithoutRules() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit NPR 10");
            SQLiteDatabase old = database.getWritableDatabase();
            old.execSQL("DROP TABLE loan_adjustments");
            old.execSQL("DROP TABLE category_rules");
            old.execSQL("ALTER TABLE categories DROP COLUMN color");
            removeNewTransactionColumns(old);
            old.setVersion(10);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertEquals(1, upgraded.entries().size());
            assertEquals("Uncategorized", upgraded.entries().get(0).category);
            assertNull(upgraded.categoryRule(true));
            upgraded.saveCategoryRules(new CategoryRule(true, "NPR", 0, 1000, "Gift"), null);
            assertEquals("Gift", upgraded.categoryRule(true).category);
        }
    }

    @Test public void maskedAccountVariantsDoNotGuessBetweenMultipleProfiles() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.createAccount("First", "bank", "1##56789");
            database.createAccount("Second", "bank", "1##16789");
            assertEquals(LedgerDatabase.ImportResult.AMBIGUOUS,
                    database.insert("bank", 1, "Your 1###6789 was deposited NPR 100"));
            assertTrue(database.entries().isEmpty());
        }
    }

    @Test public void mergedIdentifiersSurviveDeletingTransactionsAndCannotBeReused() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Your 1##56789 was deposited NPR 100");
            database.insert("bank", 2, "Your 1###6789 was debited NPR 50");
            assertEquals(2, database.deleteTransactions(null));
            assertEquals(java.util.Arrays.asList("1##56789", "1###6789"),
                    database.accounts().get(0).identifiers);
            try {
                LedgerDatabase.Account account = database.accounts().get(0);
                database.updateAccount(account.id, account.name, account.kind, null, true);
                fail("A profile with merged identifiers needs a primary identifier");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("additional identifiers"));
            }
            try {
                database.createAccount("Duplicate", "bank", "1###6789");
                fail("A merged identifier cannot belong to another account");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(1, database.accounts().size());
            }
        }
    }

    @Test public void importsTaggedAccountWithoutBypassingAccountPolicies() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            String body = "AC#008XX4321 Dr by NPR 10000 on 28Nov26 01:29:24 - FT,176887226,Get wel";
            assertEquals(LedgerDatabase.ImportResult.INSERTED, database.insert("bank", 1, body));
            LedgerDatabase.Entry entry = database.entries().get(0);
            assertEquals("AC#008XX4321", entry.account);
            assertFalse(entry.deposit);
            assertTrue(entry.readyForTotals());
            assertTrue(entry.included);
            assertEquals(1000000, entry.paisa);
            assertEquals("NPR", entry.currency);
            assertEquals("AC#008XX4321", database.accounts().get(0).identifier);
            assertEquals("bank", database.accounts().get(0).kind);
            long id = entry.accountId;
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, database.insert("bank", 1, body));
            database.updateAccount(id, "Tagged", "bank", "AC#008XX4321", false);
            assertEquals(LedgerDatabase.ImportResult.DISABLED, database.insert("bank", 2, body));
            assertEquals(LedgerDatabase.ImportResult.UNIDENTIFIED,
                    database.insert("bank", 3, "C#009XX1234 Cr by NPR 50"));
            assertEquals(1, database.entries().size());
        }
    }

    @Test public void linksPreviouslyUnassignedRecordsOnlyWhenRequested() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            String body = "AC#008XX4321 Dr by NPR 10000 on 28Nov26 01:29:24 - FT,176887226,Get wel";
            database.insert("bank", 1, body);
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, null, "Gift", false, true, entry.paisa, false, null, "NPR");
            android.content.ContentValues legacy = new android.content.ContentValues();
            legacy.put("account", "Unknown");
            database.getWritableDatabase().update("transactions", legacy, "id = ?",
                    new String[]{Long.toString(entry.id)});
            database.getWritableDatabase().delete("accounts", "id = ?",
                    new String[]{Long.toString(entry.accountId)});

            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, database.insert("bank", 1, body));
            assertEquals(1, database.recognizeUnassignedAccounts(false));
            assertNull(database.entries().get(0).accountId);
            assertTrue(database.accounts().isEmpty());
            assertEquals(1, database.recognizeUnassignedAccounts(true));
            LedgerDatabase.Entry linked = database.entries().get(0);
            assertEquals(entry.id, linked.id);
            assertEquals("AC#008XX4321", database.accounts().get(0).identifier);
            assertEquals("bank", database.accounts().get(0).kind);
            assertEquals(Long.valueOf(database.accounts().get(0).id), linked.accountId);
            assertEquals("Gift", linked.category);
            assertFalse(linked.included);
            assertEquals(1000000, linked.paisa);
            assertEquals(0, database.recognizeUnassignedAccounts(true));
        }
    }

    @Test public void unassignedAccountRecognitionRespectsDisabledProfiles() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "AC#008XX4321 Dr by NPR 100");
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, null, entry.category, entry.deposit, entry.directionKnown,
                    entry.paisa, entry.included, entry.loanId, entry.currency);
            android.content.ContentValues legacy = new android.content.ContentValues();
            legacy.put("account", "Unknown");
            database.getWritableDatabase().update("transactions", legacy, "id = ?",
                    new String[]{Long.toString(entry.id)});
            database.updateAccount(entry.accountId, "Disabled", "bank", "AC#008XX4321", false);
            assertEquals(0, database.recognizeUnassignedAccounts(false));
            assertEquals(0, database.recognizeUnassignedAccounts(true));
            assertNull(database.entries().get(0).accountId);
        }
    }

    @Test public void migratesExistingTransactionsAndLoanWithoutLosingDetails() {
        try (SQLiteDatabase old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)) {
            old.execSQL("CREATE TABLE loan_accounts (id INTEGER PRIMARY KEY, name TEXT NOT NULL, " +
                    "lent INTEGER NOT NULL, settled INTEGER NOT NULL DEFAULT 0)");
            old.execSQL("CREATE TABLE transactions (id INTEGER PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, " +
                    "account TEXT NOT NULL, deposit INTEGER NOT NULL, paisa INTEGER NOT NULL, " +
                    "remark TEXT NOT NULL, category TEXT NOT NULL DEFAULT 'Uncategorized', received_at INTEGER NOT NULL, " +
                    "body TEXT NOT NULL DEFAULT '', direction_known INTEGER NOT NULL DEFAULT 1, " +
                    "included INTEGER NOT NULL DEFAULT 0, loan_id INTEGER REFERENCES loan_accounts(id))");
            old.execSQL("INSERT INTO loan_accounts VALUES (1, 'Friend', 1, 1)");
            old.execSQL("INSERT INTO transactions VALUES (1, 'hash1', '1111#####2222', 0, 10000, " +
                    "'Dinner', 'Legacy category', 100, 'Original SMS', 1, 1, 1)");
            old.execSQL("INSERT INTO transactions VALUES (2, 'hash2', 'Unknown', 1, 20000, " +
                    "'', 'Salary', 101, '', 1, 0, NULL)");
            old.setVersion(3);
        }
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            assertEquals(1, database.accounts().size());
            LedgerDatabase.Account account = database.accounts().get(0);
            assertEquals("1111#####2222", account.identifier);
            LedgerDatabase.Entry entry = database.entries().get(1);
            assertEquals("Legacy category", entry.category);
            assertEquals("Original SMS", entry.body);
            assertEquals(Long.valueOf(1), entry.loanId);
            assertEquals(Long.valueOf(account.id), entry.accountId);
            assertTrue(entry.included);
            assertEquals("NPR", entry.currency);
            assertEquals("", entry.sender);
            assertTrue(database.loans().get(0).settled);
            assertTrue(database.categories(false).contains("Legacy category"));
            assertTrue(database.useNepaliDates());
            database.updateAccount(account.id, "Savings", "bank", account.identifier, true);
            assertEquals("Savings", database.entries().get(1).account);
            try {
                database.update(entry.id, account.id, entry.category, true, true, entry.paisa, true, entry.loanId);
                fail("Settled loan financial changes must remain blocked");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("settled loan"));
            }
        }
    }

    @Test public void currencySurvivesBackupAndSpreadsheetsAndLegacyFiles() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            source.insert("bank", 123, "Deposit USD 12.50");
            LedgerDatabase.Entry entry = source.entries().get(0);
            assertEquals("USD", entry.currency);
            source.update(entry.id, null, "Gift", true, true, entry.paisa, true, null, "USD");
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("USD", target.entries().get(0).currency);
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 1);
            legacy.getJSONArray("transactions").getJSONObject(0).remove("currency");
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals("NPR", target.entries().get(0).currency);
            for (boolean excel : new boolean[]{false, true}) {
                target.deleteTransactions(null);
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                LedgerSpreadsheet.exportFile(source, file, excel);
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(file.toByteArray()), excel);
                assertEquals("USD", target.entries().get(0).currency);
            }
            target.deleteTransactions(null);
            ByteArrayOutputStream csv = new ByteArrayOutputStream();
            LedgerSpreadsheet.exportFile(source, csv, false);
            java.util.List<java.util.List<String>> rows =
                    SpreadsheetFile.readCsv(new ByteArrayInputStream(csv.toByteArray()));
            for (java.util.List<String> row : rows) {
                row.remove(17);
                row.remove(16);
            }
            rows.get(0).remove(15);
            rows.get(1).remove(15);
            rows.get(0).set(7, "amount_npr");
            rows.get(0).remove(14);
            rows.get(1).remove(14);
            ByteArrayOutputStream oldCsv = new ByteArrayOutputStream();
            SpreadsheetFile.writeCsv(rows, oldCsv);
            LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(oldCsv.toByteArray()), false);
            assertEquals("NPR", target.entries().get(0).currency);
            source.insert("bank", 124, "Withdrawal notice");
            LedgerDatabase.Entry unknown = source.entries().get(0);
            assertEquals("UNKNOWN", unknown.currency);
            assertTrue(unknown.included);
            assertFalse(unknown.readyForTotals());
            source.update(unknown.id, null, "Uncategorized", false, true, 100, true, null, "UNKNOWN");
            assertFalse(source.entries().get(0).readyForTotals());
        }
    }

    @Test public void missingSmsRemarksAreRecoveredFromStoredTextAndMatchingInboxMessages() throws Exception {
        String body = "Account 1234 debited NPR 50. Remarks: School fee; Balance: 900";
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase restored = new LedgerDatabase(context, name + "-target")) {
            assertEquals(LedgerDatabase.ImportResult.INSERTED, source.insert("bank", 123, body));
            LedgerDatabase.Entry entry = source.entries().get(0);
            source.update(entry.id, entry.accountId, entry.category, entry.deposit, entry.directionKnown,
                    entry.paisa, entry.included, entry.loanId, entry.currency, "Personal note");
            android.content.ContentValues missing = new android.content.ContentValues();
            missing.put("remark", "");
            source.getWritableDatabase().update("transactions", missing, "id = ?",
                    new String[]{Long.toString(entry.id)});
            assertEquals("School fee", source.entries().get(0).remark);
            assertEquals(1, new TransactionSearch(source.accounts(), source.loans())
                    .filter(source.entries(), "school fee").size());
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(restored, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("School fee", restored.entries().get(0).remark);

            missing.put("body", "");
            source.getWritableDatabase().update("transactions", missing, "id = ?",
                    new String[]{Long.toString(entry.id)});
            assertEquals("", source.entries().get(0).remark);
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, source.insert("bank", 123, body));
            entry = source.entries().get(0);
            assertEquals(body, entry.body);
            assertEquals("School fee", entry.remark);
            assertEquals("Personal note", entry.userRemark);
            android.content.ContentValues saved = new android.content.ContentValues();
            saved.put("remark", "Existing imported remark");
            source.getWritableDatabase().update("transactions", saved, "id = ?",
                    new String[]{Long.toString(entry.id)});
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, source.insert("bank", 123, body));
            assertEquals("Existing imported remark", source.entries().get(0).remark);
        }
    }

    @Test public void transactionRemarksAndLoanColorsSurviveMigrationAndFiles() throws Exception {
        try (LedgerDatabase initial = new LedgerDatabase(context, name)) {
            long loan = initial.createLoan("Friend", true);
            initial.insert("bank", 123, "Withdrawal NPR 10\nremark: Original SMS remark");
            LedgerDatabase.Entry entry = initial.entries().get(0);
            initial.update(entry.id, null, entry.category, false, true, entry.paisa, true, loan, "NPR");
            SQLiteDatabase db = initial.getWritableDatabase();
            removeNewTransactionColumns(db);
            db.setVersion(15);
        }
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            LedgerDatabase.Entry entry = source.entries().get(0);
            assertEquals("", entry.userRemark);
            assertNull(entry.loanColor);
            assertEquals("Original SMS remark", entry.remark);
            source.setLoanSettled(entry.loanId, true);
            source.setLoanColor(entry.loanId, CategoryColors.VALUES[6]);
            source.update(entry.id, null, entry.category, false, true, entry.paisa, true, entry.loanId,
                    "NPR", "My personal note");
            entry = source.entries().get(0);
            assertEquals("My personal note", entry.userRemark);
            assertEquals(CategoryColors.VALUES[6], entry.loanColor);
            assertEquals("Original SMS remark", entry.remark);
            assertEquals(1, new TransactionSearch(source.accounts(), source.loans())
                    .filter(source.entries(), "personal NOTE").size());
            source.update(entry.id, null, entry.category, false, true, entry.paisa, true, entry.loanId, "NPR");
            assertEquals("My personal note", source.entries().get(0).userRemark);
            assertEquals(CategoryColors.VALUES[6], source.entries().get(0).loanColor);

            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("My personal note", target.entries().get(0).userRemark);
            assertEquals(CategoryColors.VALUES[6], target.entries().get(0).loanColor);
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 10);
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals("", target.entries().get(0).userRemark);
            assertNull(target.entries().get(0).loanColor);
            JSONObject invalid = new JSONObject(backup.toString("UTF-8"));
            invalid.getJSONArray("loan_accounts").getJSONObject(0).put("color", 123);
            try {
                LedgerBackup.restore(target, new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid loan color must be rejected");
            } catch (java.io.IOException expected) {
                assertNull(target.entries().get(0).loanColor);
            }
            target.setLoanSettled(target.loans().get(0).id, false);
            target.deleteTransactions(null);
            ByteArrayOutputStream mismatched = new ByteArrayOutputStream();
            LedgerSpreadsheet.exportFile(source, mismatched, false);
            try {
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(mismatched.toByteArray()), false);
                fail("A spreadsheet must not silently overwrite a loan account's color");
            } catch (java.io.IOException expected) {
                assertTrue(expected.getMessage().contains("matching color"));
                assertTrue(target.entries().isEmpty());
            }
            target.setLoanColor(target.loans().get(0).id, CategoryColors.VALUES[6]);
            for (boolean excel : new boolean[]{false, true}) {
                target.deleteTransactions(null);
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                LedgerSpreadsheet.exportFile(source, file, excel);
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(file.toByteArray()), excel);
                assertEquals("My personal note", target.entries().get(0).userRemark);
                assertEquals(CategoryColors.VALUES[6], target.entries().get(0).loanColor);
            }
            entry = source.entries().get(0);
            source.update(entry.id, null, entry.category, false, true, entry.paisa, true, entry.loanId,
                    "NPR", "");
            source.setLoanColor(entry.loanId, null);
            assertEquals("", source.entries().get(0).userRemark);
            assertNull(source.entries().get(0).loanColor);
        }
    }

    @Test public void legacyTransactionColorsMigrateToLoanAccountAndFollowItsLinks() throws Exception {
        long loan, other;
        try (LedgerDatabase initial = new LedgerDatabase(context, name)) {
            loan = initial.createLoan("Friend", true);
            other = initial.createLoan("Other", true);
            initial.insert("bank", 100, "Withdrawal NPR 10");
            initial.insert("bank", 200, "Withdrawal NPR 20");
            for (LedgerDatabase.Entry entry : initial.entries()) {
                initial.update(entry.id, null, entry.category, false, true, entry.paisa, true, loan, "NPR");
                android.content.ContentValues values = new android.content.ContentValues();
                values.put("loan_color", entry.timestamp == 100 ? CategoryColors.VALUES[1] : CategoryColors.VALUES[6]);
                initial.getWritableDatabase().update("transactions", values, "id = ?",
                        new String[]{Long.toString(entry.id)});
            }
            SQLiteDatabase db = initial.getWritableDatabase();
            db.execSQL("ALTER TABLE loan_accounts DROP COLUMN color");
            db.setVersion(16);
        }
        try (LedgerDatabase db = new LedgerDatabase(context, name);
             LedgerDatabase restored = new LedgerDatabase(context, name + "-target")) {
            assertEquals(CategoryColors.VALUES[6], at(db, 100).loanColor);
            assertEquals(CategoryColors.VALUES[6], at(db, 200).loanColor);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            LedgerBackup.write(db, out);
            JSONObject legacy = new JSONObject(out.toString("UTF-8"));
            legacy.put("version", 11);
            LedgerBackup.restore(restored, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals(CategoryColors.VALUES[6], at(restored, 100).loanColor);
            db.setLoanColor(loan, CategoryColors.VALUES[2]);
            assertEquals(CategoryColors.VALUES[2], at(db, 100).loanColor);
            assertEquals(CategoryColors.VALUES[2], at(db, 200).loanColor);
            LedgerDatabase.Entry entry = at(db, 100);
            db.update(entry.id, null, entry.category, false, true, entry.paisa, true, other, "NPR");
            assertNull(at(db, 100).loanColor);
            assertEquals(CategoryColors.VALUES[2], at(db, 200).loanColor);
            db.setLoanColor(other, CategoryColors.VALUES[5]);
            assertEquals(CategoryColors.VALUES[5], at(db, 100).loanColor);
            db.setLoanColor(loan, null);
            assertNull(at(db, 200).loanColor);
        }
    }

    @Test public void includedUnclearRecordsSurviveBackupAndSpreadsheet() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            source.insert("bank", 1, "Deposit and withdrawal $100");
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertTrue(target.entries().get(0).included);
            assertFalse(target.entries().get(0).readyForTotals());
            for (boolean excel : new boolean[]{false, true}) {
                target.deleteTransactions(null);
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                LedgerSpreadsheet.exportFile(source, file, excel);
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(file.toByteArray()), excel);
                assertTrue(target.entries().get(0).included);
                assertFalse(target.entries().get(0).readyForTotals());
            }
        }
    }

    @Test public void senderBackfillAndFilesPreserveTransactionChoices() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            long account = source.createAccount("Savings", "bank", "1234");
            String body = "Account 1234 deposited NPR 100";
            source.insert("BANKSMS", 10, body);
            LedgerDatabase.Entry entry = source.entries().get(0);
            source.setTransactionIncluded(entry.id, false);
            android.content.ContentValues missing = new android.content.ContentValues();
            missing.put("sms_sender", "");
            source.getWritableDatabase().update("transactions", missing, "id = ?",
                    new String[]{Long.toString(entry.id)});
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, source.insert("BANKSMS", 10, body));
            assertEquals("BANKSMS", source.entries().get(0).sender);
            assertFalse(source.entries().get(0).included);
            assertEquals(Long.valueOf(account), source.entries().get(0).accountId);
            assertEquals(1, source.entries().size());
            android.content.ContentValues present = new android.content.ContentValues();
            present.put("sms_sender", "Custom sender");
            source.getWritableDatabase().update("transactions", present, "id = ?",
                    new String[]{Long.toString(entry.id)});
            source.insert("BANKSMS", 10, body);
            assertEquals("Custom sender", source.entries().get(0).sender);
            present.put("sms_sender", "BANKSMS");
            source.getWritableDatabase().update("transactions", present, "id = ?",
                    new String[]{Long.toString(entry.id)});

            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("BANKSMS", target.entries().get(0).sender);
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 3);
            legacy.getJSONArray("transactions").getJSONObject(0).remove("sms_sender");
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertEquals("", target.entries().get(0).sender);
            for (boolean excel : new boolean[]{false, true}) {
                target.deleteTransactions(null);
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                LedgerSpreadsheet.exportFile(source, file, excel);
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(file.toByteArray()), excel);
                assertEquals("BANKSMS", target.entries().get(0).sender);
                assertFalse(target.entries().get(0).included);
            }
            target.deleteTransactions(null);
            ByteArrayOutputStream csv = new ByteArrayOutputStream();
            LedgerSpreadsheet.exportFile(source, csv, false);
            java.util.List<java.util.List<String>> rows =
                    SpreadsheetFile.readCsv(new ByteArrayInputStream(csv.toByteArray()));
            for (java.util.List<String> row : rows) {
                row.remove(17);
                row.remove(16);
            }
            rows.get(0).remove(15);
            rows.get(1).remove(15);
            ByteArrayOutputStream oldCsv = new ByteArrayOutputStream();
            SpreadsheetFile.writeCsv(rows, oldCsv);
            LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(oldCsv.toByteArray()), false);
            assertEquals("", target.entries().get(0).sender);

            long other = source.createAccount("Other", "bank", "5678");
            entry = source.entries().get(0);
            source.update(entry.id, other, entry.category, entry.deposit, entry.directionKnown,
                    entry.paisa, entry.included, entry.loanId, entry.currency);
            assertTrue(AccountRecords.senderNames(AccountRecords.forAccount(source.entries(), account)).isEmpty());
            assertEquals(java.util.Collections.singletonList("BANKSMS"),
                    AccountRecords.senderNames(AccountRecords.forAccount(source.entries(), other)));
        }
    }

    @Test public void importedBankNameIsAppendedWithoutOverwritingCustomNames() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            db.insert("bank", 1, "Your 1234 was deposited NPR 100\nBank: Example Bank");
            LedgerDatabase.Account account = db.accounts().get(0);
            assertEquals("1234 - Example Bank", account.name);
            assertEquals("bank", account.kind);
            db.updateAccount(account.id, "Personal savings", "bank", "1234", true);
            db.insert("bank", 2, "Your 1234 was deposited NPR 20\nBank: Example Bank");
            assertEquals("Personal savings", db.accounts().get(0).name);
            db.deleteTransactions(null);
            assertEquals("Personal savings", db.accounts().get(0).name);
        }
    }

    @Test public void accountInclusionIsScopedAndSettledLoanChangesAreAtomic() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            long account = db.createAccount("First", "bank", "1234");
            long other = db.createAccount("Second", "bank", "5678");
            db.insert("bank", 1, "Your 1234 was deposited NPR 100");
            db.insert("bank", 2, "Your 1234 was withdrawn NPR 50");
            db.insert("bank", 3, "Your 5678 was deposited NPR 20");
            LedgerDatabase.Entry linked = db.entries().get(1);
            long loan = db.createLoan("Friend", true);
            db.update(linked.id, account, linked.category, false, true, linked.paisa, true, loan);
            db.setLoanSettled(loan, true);
            assertEquals(0, db.setAccountTransactionsIncluded(account, true));
            try {
                db.setAccountTransactionsIncluded(account, false);
                fail("A settled loan must block the whole operation");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("settled loans"));
            }
            for (LedgerDatabase.Entry entry : db.entries()) assertTrue(entry.included);
            db.setLoanSettled(loan, false);
            assertEquals(2, db.setAccountTransactionsIncluded(account, false));
            assertTrue(db.entries().get(0).included);
            assertEquals(Long.valueOf(other), db.entries().get(0).accountId);
            assertFalse(db.entries().get(1).included);
            assertFalse(db.entries().get(2).included);
            assertEquals(2, db.setAccountTransactionsIncluded(account, true));
            for (LedgerDatabase.Entry entry : db.entries()) assertTrue(entry.included);
        }
    }

    @Test public void backupRestoresAllDataAndRollsBackInvalidReferences() throws Exception {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long account = database.createAccount("Savings", "bank", "1111");
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 123, "Your 1111 has been withdrawn by nrs 100\nremark: dinner");
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, account, "Dinner", false, true, 10000, true, loan);
            database.setLoanSettled(loan, true);
            database.setNepaliDates(false);
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(database, backup);

            database.updateAccount(account, "Changed", "bank", "1111", false);
            database.setNepaliDates(true);
            JSONObject invalid = new JSONObject(backup.toString("UTF-8"));
            invalid.getJSONArray("transactions").getJSONObject(0).put("account_id", 99999);
            try {
                LedgerBackup.restore(database, new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid foreign key must fail");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals("Changed", database.accounts().get(0).name);
                assertTrue(database.useNepaliDates());
                assertEquals(1, database.entries().size());
            }

            LedgerBackup.restore(database, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("Savings", database.accounts().get(0).name);
            assertTrue(database.accounts().get(0).importEnabled);
            assertFalse(database.useNepaliDates());
            assertTrue(database.loans().get(0).settled);
            assertEquals("Dinner", database.entries().get(0).category);
            assertTrue(database.entries().get(0).included);
            assertEquals(Long.valueOf(loan), database.entries().get(0).loanId);
            assertTrue(database.categories(false).contains("Dinner"));
        }
    }

    @Test public void loanAdjustmentsSurviveBackupAndEnforceSettledLoans() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            long loan = source.createLoan("Friend", true);
            source.saveLoanAdjustment(null, loan, true, 12000, "NPR", "opening");
            source.saveLoanAdjustment(null, loan, false, 3000, "USD", "cash");
            assertEquals(2, source.loanAdjustments().size());
            LedgerDatabase.LoanAdjustment adjustment = source.loanAdjustments().get(0);
            source.saveLoanAdjustment(adjustment.id, loan, false, 4000, "USD", " corrected ");
            assertEquals("corrected", source.loanAdjustments().get(0).remark);
            source.setLoanSettled(loan, true);
            try {
                source.deleteLoanAdjustment(adjustment.id, loan);
                fail("Settled loans must reject adjustment changes");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Reopen"));
            }
            try {
                source.saveLoanAdjustment(null, loan, true, 1, "NPR", "");
                fail("Settled loans must reject new adjustments");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Reopen"));
            }
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals(2, target.loanAdjustments().size());
            assertEquals("corrected", target.loanAdjustments().get(0).remark);
            assertEquals(4000, target.loanAdjustments().get(0).paisa);
            assertTrue(target.loans().get(0).settled);
            assertTrue(target.entries().isEmpty());
            JSONObject invalid = new JSONObject(backup.toString("UTF-8"));
            invalid.getJSONArray("loan_adjustments").getJSONObject(0).put("loan_id", 99999);
            try {
                LedgerBackup.restore(target,
                        new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid loan reference must reject the backup");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(2, target.loanAdjustments().size());
                assertEquals("Friend", target.loans().get(0).name);
            }
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 7);
            legacy.remove("loan_adjustments");
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertTrue(target.loanAdjustments().isEmpty());
            source.setLoanSettled(loan, false);
            source.deleteLoanAdjustment(adjustment.id, loan);
            assertEquals(1, source.loanAdjustments().size());
        }
    }

    @Test public void versionTwelveUpgradePreservesLoans() {
        try (LedgerDatabase initial = new LedgerDatabase(context, name)) {
            initial.createLoan("Existing", true);
            SQLiteDatabase db = initial.getWritableDatabase();
            db.execSQL("DROP TABLE loan_adjustments");
            removeNewTransactionColumns(db);
            db.setVersion(12);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertEquals("Existing", upgraded.loans().get(0).name);
            assertTrue(upgraded.showDashboardUsd());
            upgraded.saveLoanAdjustment(null, upgraded.loans().get(0).id, true, 100, "NPR", "old balance");
            assertEquals(1, upgraded.loanAdjustments().size());
        }
    }

    @Test public void versionThirteenUpgradeDefaultsToShowingUsd() {
        try (LedgerDatabase initial = new LedgerDatabase(context, name)) {
            initial.createLoan("Existing", true);
            SQLiteDatabase db = initial.getWritableDatabase();
            db.delete("app_settings", "key = ?", new String[]{"dashboard_show_usd"});
            removeNewTransactionColumns(db);
            db.setVersion(13);
        }
        try (LedgerDatabase upgraded = new LedgerDatabase(context, name)) {
            assertTrue(upgraded.showDashboardUsd());
            assertEquals("Existing", upgraded.loans().get(0).name);
        }
    }

    @Test public void dashboardCurrencyPreferenceRoundTripsAndOldBackupsDefaultToShowingUsd() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            assertTrue(source.showDashboardUsd());
            source.setShowDashboardUsd(false);
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(source, backup);
            LedgerBackup.restore(target, new ByteArrayInputStream(backup.toByteArray()));
            assertFalse(target.showDashboardUsd());
            JSONObject legacy = new JSONObject(backup.toString("UTF-8"));
            legacy.put("version", 8);
            org.json.JSONArray settings = legacy.getJSONArray("app_settings");
            for (int i = settings.length() - 1; i >= 0; i--) {
                if (settings.getJSONObject(i).getString("key").equals("dashboard_show_usd")) settings.remove(i);
            }
            LedgerBackup.restore(target, new ByteArrayInputStream(legacy.toString().getBytes(StandardCharsets.UTF_8)));
            assertTrue(target.showDashboardUsd());
            JSONObject invalid = new JSONObject(backup.toString("UTF-8"));
            org.json.JSONArray invalidSettings = invalid.getJSONArray("app_settings");
            for (int i = 0; i < invalidSettings.length(); i++) {
                if (invalidSettings.getJSONObject(i).getString("key").equals("dashboard_show_usd")) {
                    invalidSettings.getJSONObject(i).put("value", "invalid");
                }
            }
            try {
                LedgerBackup.restore(target,
                        new ByteArrayInputStream(invalid.toString().getBytes(StandardCharsets.UTF_8)));
                fail("Invalid preference must reject backup");
            } catch (java.io.IOException expected) {
                assertTrue(target.showDashboardUsd());
            }
        }
    }

    @Test public void spreadsheetRoundTripsCsvAndExcelAndRejectsPartialImport() throws Exception {
        try (LedgerDatabase source = new LedgerDatabase(context, name);
             LedgerDatabase target = new LedgerDatabase(context, name + "-target")) {
            long account = source.createAccount("Savings", "bank", "1111");
            long loan = source.createLoan("Friend", true);
            source.insert("bank", 123, "Your 1111 has been withdrawn by nrs 100\nremark: =dinner, \"food\"");
            LedgerDatabase.Entry original = source.entries().get(0);
            source.update(original.id, account, "Dinner", false, true, 10000, true, loan);
            target.createAccount("Savings", "bank", "1111");
            target.createLoan("Friend", true);
            for (boolean excel : new boolean[]{false, true}) {
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                LedgerSpreadsheet.exportFile(source, file, excel);
                LedgerSpreadsheet.Result result =
                        LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(file.toByteArray()), excel);
                assertEquals(1, result.imported);
                LedgerDatabase.Entry imported = target.entries().get(0);
                assertEquals(original.body, imported.body);
                assertEquals("=dinner, \"food\"", imported.remark);
                assertEquals("Dinner", imported.category);
                assertTrue(imported.included);
                assertNotNull(imported.accountId);
                assertNotNull(imported.loanId);
                assertEquals(1, LedgerSpreadsheet.importFile(target,
                        new ByteArrayInputStream(file.toByteArray()), excel).duplicates);
                target.deleteTransactions(null);
            }
            ByteArrayOutputStream exported = new ByteArrayOutputStream();
            LedgerSpreadsheet.exportFile(source, exported, false);
            java.util.List<java.util.List<String>> rows = SpreadsheetFile.readCsv(new ByteArrayInputStream(exported.toByteArray()));
            java.util.List<String> bad = new java.util.ArrayList<>(rows.get(1));
            bad.set(0, "another-reference");
            bad.set(6, "invalid");
            rows.add(bad);
            ByteArrayOutputStream invalid = new ByteArrayOutputStream();
            SpreadsheetFile.writeCsv(rows, invalid);
            try {
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(invalid.toByteArray()), false);
                fail("Invalid row must fail");
            } catch (java.io.IOException expected) {
                assertTrue(expected.getMessage().contains("Row 3"));
                assertTrue(target.entries().isEmpty());
            }
            bad.set(6, "withdrawal");
            bad.set(14, "USD");
            invalid.reset();
            SpreadsheetFile.writeCsv(rows, invalid);
            try {
                LedgerSpreadsheet.importFile(target, new ByteArrayInputStream(invalid.toByteArray()), false);
                fail("A new USD loan link must fail");
            } catch (java.io.IOException expected) {
                assertTrue(expected.getMessage().contains("Row 3"));
                assertTrue(expected.getMessage().contains("NPR"));
                assertTrue(target.entries().isEmpty());
            }
        }
    }

    @Test public void deletingSettledLoanTransactionsIsBlocked() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 1, "Deposit of nrs 50");
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, null, "Gift", true, true, 5000, true, loan);
            database.setLoanSettled(loan, true);
            try {
                database.setTransactionIncluded(entry.id, false);
                fail("Settled loan inclusion should remain unchanged");
            } catch (IllegalStateException expected) {
                assertTrue(database.entries().get(0).included);
            }
            try {
                database.deleteTransactions(null);
                fail("Settled loan deletion should be blocked");
            } catch (IllegalStateException expected) {
                assertEquals(1, database.entries().size());
            }
            database.setLoanSettled(loan, false);
            assertEquals(1, database.deleteTransactions(entry.id));
        }
    }

    @Test public void categoryManagementUpdatesOnlyTheMatchingDirection() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            database.insert("bank", 1, "Deposit of nrs 50");
            database.insert("bank", 2, "Withdrawal of nrs 25");
            for (LedgerDatabase.Entry entry : database.entries()) {
                database.update(entry.id, null, "Transfer", entry.deposit, true, entry.paisa, true, null);
            }
            database.renameCategory("Transfer", "Outgoing transfer", false);
            assertEquals("Outgoing transfer", database.entries().get(0).category);
            assertEquals("Transfer", database.entries().get(1).category);
            database.deleteCategory("Outgoing transfer", false);
            assertEquals("Uncategorized", database.entries().get(0).category);
            assertEquals("Transfer", database.entries().get(1).category);
            assertTrue(database.entries().get(0).included);
        }
    }

    @Test public void readsSharedStringsAndRejectsFormulaCells() throws Exception {
        assertEquals(java.util.Arrays.asList(java.util.Arrays.asList("header"), java.util.Arrays.asList("value")),
                SpreadsheetFile.readXlsx(new ByteArrayInputStream(excelFixture(false))));
        try {
            SpreadsheetFile.readXlsx(new ByteArrayInputStream(excelFixture(true)));
            fail("Formula cells must not be evaluated or imported");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("Formula"));
        }
    }

    private byte[] excelFixture(boolean formula) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(output)) {
            zipEntry(zip, "xl/workbook.xml", "<workbook xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                    "<sheets><sheet r:id=\"rId1\"/></sheets></workbook>");
            zipEntry(zip, "xl/_rels/workbook.xml.rels", "<Relationships>" +
                    "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
            zipEntry(zip, "xl/sharedStrings.xml", "<sst><si><t>header</t></si><si><r><t>val</t></r><r><t>ue</t></r></si></sst>");
            zipEntry(zip, "xl/worksheets/sheet1.xml", "<worksheet><sheetData>" +
                    "<row><c r=\"A1\" t=\"s\"><v>0</v></c></row><row><c r=\"A2\" t=\"s\">" +
                    (formula ? "<f>1+1</f>" : "") + "<v>1</v></c></row></sheetData></worksheet>");
        }
        return output.toByteArray();
    }

    private void zipEntry(java.util.zip.ZipOutputStream zip, String path, String content) throws Exception {
        zip.putNextEntry(new java.util.zip.ZipEntry(path));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    @Test public void filteringAndReimportPreserveExistingRecords() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long id = database.createAccount("Savings", "bank", "1111#####2222");
            String body = "Your 1111#####2222 has been deposited by nrs 100";
            database.updateAccount(id, "Savings", "bank", "1111#####2222", false);
            assertEquals(LedgerDatabase.ImportResult.DISABLED, database.insert("bank", 1, body));
            assertEquals(LedgerDatabase.ImportResult.UNIDENTIFIED,
                    database.insert("bank", 2, "Deposit of nrs 50"));
            assertEquals(LedgerDatabase.ImportResult.UNIDENTIFIED,
                    database.insert("bank", 3, "Your 9999 has been deposited by nrs 50"));
            assertTrue(database.entries().isEmpty());
            database.updateAccount(id, "Savings", "bank", "1111#####2222", true);
            assertEquals(LedgerDatabase.ImportResult.INSERTED, database.insert("bank", 1, body));
            assertEquals(LedgerDatabase.ImportResult.DUPLICATE, database.insert("bank", 1, body));
            assertEquals(Long.valueOf(id), database.entries().get(0).accountId);
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 3, "Your 9999 has been deposited by nrs 50"));
            assertEquals(2, database.accounts().size());
            database.updateAccount(id, "Savings", "bank", "1111#####2222", false);
            assertEquals(2, database.entries().size());
        }
    }

    @Test public void accountCanBeCreatedWithImportDisabled() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long id = database.createAccount("Wallet", "wallet", "1234", false);
            assertFalse(database.accounts().get(0).importEnabled);
            assertEquals(LedgerDatabase.ImportResult.DISABLED,
                    database.insert("wallet", 1, "Your 1234 has been deposited by nrs 100"));
            database.updateAccount(id, "Wallet", "wallet", null, true);
            assertTrue(database.accounts().get(0).importEnabled);
            try {
                database.createAccount("Invalid", "bank", null, false);
                fail("A disabled account requires an SMS identifier");
            } catch (IllegalArgumentException expected) {
                assertEquals(1, database.accounts().size());
            }
        }
    }

    @Test public void deletingLoanPreservesTransactionsAndRollsBackOnFailure() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long account = database.createAccount("Savings", "bank", "1234");
            long loan = database.createLoan("Friend", true);
            long otherLoan = database.createLoan("Other", false);
            database.saveLoanAdjustment(null, otherLoan, true, 2500, "NPR", "Other balance");
            database.insert("bank", 1, "Your 1234 was withdrawn NPR 25");
            LedgerDatabase.Entry entry = database.entries().get(0);
            database.update(entry.id, account, "Transfer", false, true, entry.paisa, true, loan, "NPR");
            database.insert("bank", 2, "Your 1234 was deposited NPR 5");
            LedgerDatabase.Entry deposit = database.entries().get(0);
            database.update(deposit.id, account, "Income", true, true, deposit.paisa, true, loan, "NPR");
            database.saveLoanAdjustment(null, loan, true, 1000, "USD", "Old cash");
            database.setLoanSettled(loan, true);
            try {
                database.deleteLoan(loan);
                fail("A settled loan must be reopened first");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("Reopen"));
            }
            assertEquals(Long.valueOf(loan), database.entries().get(0).loanId);
            database.setLoanSettled(loan, false);
            database.getWritableDatabase().execSQL("CREATE TRIGGER block_loan_delete BEFORE DELETE ON loan_accounts " +
                    "BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            try {
                database.deleteLoan(loan);
                fail("Deletion must roll back if the account cannot be deleted");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(Long.valueOf(loan), database.entries().get(0).loanId);
                assertEquals(2, database.loanAdjustments().size());
            }
            database.getWritableDatabase().execSQL("DROP TRIGGER block_loan_delete");
            database.deleteLoan(loan);
            assertEquals(otherLoan, database.loans().get(0).id);
            assertEquals(1, database.loanAdjustments().size());
            assertEquals(otherLoan, database.loanAdjustments().get(0).loanId);
            assertEquals(2, database.entries().size());
            for (LedgerDatabase.Entry kept : database.entries()) {
                assertNull(kept.loanId);
                assertTrue(kept.included);
                assertEquals(Long.valueOf(account), kept.accountId);
                if (kept.id == entry.id) {
                    assertEquals(entry.paisa, kept.paisa);
                    assertFalse(kept.deposit);
                } else {
                    assertEquals(deposit.id, kept.id);
                    assertEquals(deposit.paisa, kept.paisa);
                    assertTrue(kept.deposit);
                }
            }
        }
    }

    @Test public void deletingAccountDeletesOnlyItsTransactionsAndRollsBackOnFailure() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long account = database.createAccount("Savings", "bank", "1234");
            long merged = database.createAccount("Second", "bank", "9999");
            long other = database.createAccount("Wallet", "wallet", "5678");
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 1, "Your 1234 was withdrawn NPR 25");
            database.insert("bank", 2, "Your 9999 was deposited NPR 15");
            database.insert("wallet", 3, "Your 5678 was deposited NPR 10");
            database.mergeAccounts(account, merged);
            for (LedgerDatabase.Entry entry : database.entries()) {
                if (entry.accountId != null && entry.accountId == account && !entry.deposit) {
                    database.update(entry.id, account, "Transfer", false, true, entry.paisa, true, loan, "NPR");
                }
            }
            database.setLoanSettled(loan, true);
            try {
                database.deleteAccount(account);
                fail("Settled loan transactions must block deletion");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("settled loans"));
            }
            assertEquals(2, database.accounts().size());
            assertEquals(3, database.entries().size());
            database.setLoanSettled(loan, false);
            database.getWritableDatabase().execSQL("CREATE TRIGGER block_account_delete BEFORE DELETE ON accounts " +
                    "BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            try {
                database.deleteAccount(account);
                fail("Account deletion must roll back if profile deletion fails");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(2, database.accounts().size());
                assertEquals(3, database.entries().size());
            }
            database.getWritableDatabase().execSQL("DROP TRIGGER block_account_delete");
            database.deleteAccount(account);
            assertEquals(1, database.accounts().size());
            assertEquals(other, database.accounts().get(0).id);
            assertEquals(1, database.entries().size());
            assertEquals(Long.valueOf(other), database.entries().get(0).accountId);
            assertEquals(loan, database.loans().get(0).id);
            assertEquals(LedgerDatabase.ImportResult.INSERTED,
                    database.insert("bank", 1, "Your 1234 was withdrawn NPR 25"));
            assertEquals(2, database.accounts().size());
        }
    }

    @Test public void newLoanLinksRequireNprButLegacyUsdLinksRemainEditable() throws Exception {
        try (LedgerDatabase database = new LedgerDatabase(context, name);
             LedgerDatabase restored = new LedgerDatabase(context, name + "-target")) {
            long account = database.createAccount("Savings", "bank", "1234");
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 1, "Your 1234 was withdrawn USD 25");
            LedgerDatabase.Entry entry = database.entries().get(0);
            try {
                database.update(entry.id, account, "Transfer", false, true, entry.paisa, true, loan, "USD");
                fail("New USD loan links must be rejected");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("NPR"));
            }
            android.content.ContentValues legacy = new android.content.ContentValues();
            legacy.put("loan_id", loan);
            database.getWritableDatabase().update("transactions", legacy, "id = ?",
                    new String[]{Long.toString(entry.id)});
            database.update(entry.id, account, "Transfer", false, true, entry.paisa, true, loan, "USD");
            assertEquals(Long.valueOf(loan), database.entries().get(0).loanId);
            ByteArrayOutputStream backup = new ByteArrayOutputStream();
            LedgerBackup.write(database, backup);
            LedgerBackup.restore(restored, new ByteArrayInputStream(backup.toByteArray()));
            assertEquals("USD", restored.entries().get(0).currency);
            assertEquals(Long.valueOf(loan), restored.entries().get(0).loanId);
            database.update(entry.id, account, "Transfer", false, true, entry.paisa, true, null, "USD");
            assertNull(database.entries().get(0).loanId);
        }
    }

    @Test public void accountCanKeepOrDeleteItsTransactionsWithoutDeletingProfile() {
        try (LedgerDatabase database = new LedgerDatabase(context, name)) {
            long account = database.createAccount("Savings", "bank", "1234");
            long other = database.createAccount("Other", "bank", "5678");
            long loan = database.createLoan("Friend", true);
            database.insert("bank", 1, "Your 1234 has been withdrawn by NPR 25");
            database.insert("bank", 2, "Your 5678 has been deposited by NPR 10");
            LedgerDatabase.Entry entry = database.entries().get(1);
            database.update(entry.id, account, "Transfer", false, true, 2500, true, loan, "NPR");
            database.setLoanSettled(loan, true);
            database.updateAccount(account, "Savings", "bank", "1234", true, false);
            assertEquals(2, database.entries().size());
            try {
                database.updateAccount(account, "Renamed", "bank", "1234", false, true);
                fail("Settled loan must block deletion and account changes");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("settled loans"));
            }
            assertEquals(2, database.entries().size());
            assertEquals("Savings", database.entries().get(1).account);
            assertTrue(database.loans().get(0).settled);
            database.setLoanSettled(loan, false);
            database.updateAccount(account, "Renamed", "bank", "1234", false, true);
            assertEquals(2, database.accounts().size());
            assertEquals(1, database.entries().size());
            assertEquals(Long.valueOf(other), database.entries().get(0).accountId);
            assertEquals(LedgerDatabase.ImportResult.DISABLED,
                    database.insert("bank", 1, "Your 1234 has been withdrawn by USD 25"));
        }
    }
}
