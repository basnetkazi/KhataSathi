package com.example.smsledger;

import android.content.Context;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteException;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SmsScanTest {
    private Context context;
    private String name;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        name = "sms-scan-" + UUID.randomUUID() + ".db";
    }

    @After public void tearDown() {
        context.deleteDatabase(name);
        context.deleteSharedPreferences(name + "-prefs");
    }

    private MatrixCursor messages() {
        return new MatrixCursor(new String[]{"address", "date_sent", "date", "body"});
    }

    @Test public void countsScannedDuplicatesIgnoredAndSkippedAndKeepsBoundary() {
        try (LedgerDatabase db = new LedgerDatabase(context, name);
             MatrixCursor cursor = messages()) {
            db.createAccount("Enabled", "bank", "1234");
            long disabled = db.createAccount("Disabled", "bank", "5678");
            db.insert("bank", 100, "Your 1234 was deposited NPR 1");
            db.insert("bank", 200, "Your 1234 was deposited NPR 2");
            db.updateAccount(disabled, "Disabled", "bank", "5678", false);
            cursor.addRow(new Object[]{"bank", 100, 100, "Your 1234 was deposited NPR 1"});
            cursor.addRow(new Object[]{"bank", 200, 201, "Your 1234 was deposited NPR 2"});
            cursor.addRow(new Object[]{"bank", 0, 201, "Your 1234 was deposited NPR 3"});
            cursor.addRow(new Object[]{"other", 202, 202, "Hello"});
            cursor.addRow(new Object[]{"bank", 203, 203, "Your 5678 was deposited NPR 4"});
            SmsScan.Result result = SmsScan.scanCursor(db, cursor, 200L, true, new AtomicBoolean());
            assertEquals(4, result.scanned);
            assertEquals(1, result.imported);
            assertEquals(1, result.duplicates);
            assertEquals(1, result.ignored);
            assertEquals(1, result.disabled);
            assertEquals(1, result.removed);
            assertEquals(2, db.entries().size());
            assertEquals(201, db.entries().get(0).timestamp);
            assertEquals(200, db.entries().get(1).timestamp);
            assertTrue(result.summary().contains("Already existing: 1"));
        }
    }

    @Test public void failureRollsBackDeletionAndPartialImport() {
        try (LedgerDatabase db = new LedgerDatabase(context, name);
             MatrixCursor cursor = messages()) {
            db.insert("bank", 100, "Deposit NPR 1");
            db.getWritableDatabase().execSQL("CREATE TRIGGER scan_failure BEFORE INSERT ON transactions " +
                    "WHEN NEW.received_at = 201 BEGIN SELECT RAISE(ABORT, 'test failure'); END");
            cursor.addRow(new Object[]{"bank", 200, 200, "Deposit NPR 2"});
            cursor.addRow(new Object[]{"bank", 201, 201, "Deposit NPR 3"});
            try {
                SmsScan.scanCursor(db, cursor, 200L, true, new AtomicBoolean());
                fail("Scan must report an insertion failure");
            } catch (SQLiteException expected) {
                assertEquals(1, db.entries().size());
                assertEquals(100, db.entries().get(0).timestamp);
            }
        }
    }

    @Test public void settledLoanAndCancellationPreventDestructiveScan() {
        try (LedgerDatabase db = new LedgerDatabase(context, name)) {
            db.insert("bank", 100, "Deposit NPR 1");
            LedgerDatabase.Entry entry = db.entries().get(0);
            long loan = db.createLoan("Friend", true);
            db.update(entry.id, entry.accountId, entry.category, true, true, entry.paisa, true, loan, "NPR");
            db.setLoanSettled(loan, true);
            try (MatrixCursor cursor = messages()) {
                try {
                    SmsScan.scanCursor(db, cursor, 200L, true, new AtomicBoolean());
                    fail("Settled loan must block deletion");
                } catch (IllegalStateException expected) {
                    assertTrue(expected.getMessage().contains("settled"));
                }
            }
            db.setLoanSettled(loan, false);
            try (MatrixCursor cursor = messages()) {
                try {
                    SmsScan.scanCursor(db, cursor, 200L, true, new AtomicBoolean(true));
                    fail("Cancelled scan must roll back");
                } catch (CancellationException expected) {
                    assertEquals(1, db.entries().size());
                }
            }
        }
    }

    @Test public void lookbackUsesLocalCalendarMonthAndDayBoundary() {
        ZoneId zone = ZoneId.of("America/New_York");
        long start = SmsScan.startOfDay(LocalDate.of(2026, 3, 8), zone);
        assertEquals(LocalDate.of(2026, 3, 8).atStartOfDay(zone).toInstant().toEpochMilli(), start);
        assertEquals(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31).minusMonths(1));
    }

    @Test public void providerScanPersistsSummaryAndSecondScanCountsDuplicates() {
        org.junit.Assume.assumeTrue(context.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED);
        Context isolated = new android.content.ContextWrapper(context) {
            @Override public android.database.sqlite.SQLiteDatabase openOrCreateDatabase(
                    String ignored, int mode, android.database.sqlite.SQLiteDatabase.CursorFactory factory,
                    android.database.DatabaseErrorHandler handler) {
                return super.openOrCreateDatabase(name, mode, factory, handler);
            }
            @Override public android.content.SharedPreferences getSharedPreferences(String ignored, int mode) {
                return super.getSharedPreferences(name + "-prefs", mode);
            }
        };
        SmsScan.Result first = SmsScan.run(isolated, SmsScan.oneMonthAgo(), false, false, new AtomicBoolean());
        SmsScan.Result second = SmsScan.run(isolated, SmsScan.oneMonthAgo(), false, false, new AtomicBoolean());
        assertEquals(first.scanned, first.imported + first.duplicates + first.ignored + first.disabled + first.unresolved);
        assertEquals(first.scanned, second.scanned);
        assertEquals(0, second.imported);
        assertEquals(first.imported + first.duplicates, second.duplicates);
        assertTrue(isolated.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("last_sms_scan", "").contains("Scanned: " + second.scanned));
    }

    @Test public void automaticLookbackRespectsLaterCustomCutoff() {
        android.content.SharedPreferences prefs = context.getSharedPreferences(name + "-prefs", Context.MODE_PRIVATE);
        Context isolated = new android.content.ContextWrapper(context) {
            @Override public android.content.SharedPreferences getSharedPreferences(String ignored, int mode) {
                return prefs;
            }
        };
        LocalDate recent = LocalDate.now().minusDays(5);
        prefs.edit().putString("sms_lookback", "CUSTOM").putString("sms_custom_start", recent.toString()).commit();
        assertEquals(SmsScan.startOfDay(recent, ZoneId.systemDefault()), SmsScan.automaticStart(isolated));
        prefs.edit().putString("sms_lookback", "THREE_MONTHS").commit();
        assertEquals(SmsScan.oneMonthAgo(), SmsScan.automaticStart(isolated));
    }

    @Test public void automaticRefreshSchedulesARecurringPersistedJob() {
        org.junit.Assume.assumeTrue(context.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED);
        try {
            assertTrue(SmsRefreshJob.schedule(context));
            android.app.job.JobScheduler scheduler = (android.app.job.JobScheduler)
                    context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            boolean found = false;
            for (android.app.job.JobInfo job : scheduler.getAllPendingJobs()) {
                if (job.getService().getClassName().equals(SmsRefreshJob.class.getName())) {
                    found = true;
                    assertTrue(job.isPeriodic());
                    assertTrue(job.isPersisted());
                    assertEquals(15 * 60 * 1000L, job.getIntervalMillis());
                }
            }
            assertTrue(found);
        } finally {
            SmsRefreshJob.cancel(context);
        }
    }
}
