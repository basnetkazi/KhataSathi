package com.example.smsledger;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.provider.Telephony;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

final class SmsScan {
    static final class Result {
        int scanned, imported, duplicates, ignored, disabled, unresolved, removed, recognizable;

        String summary() {
            return "Scanned: " + scanned + "\nImported: " + imported + "\nAlready existing: " + duplicates +
                    "\nNot transactions: " + ignored + "\nSkipped disabled accounts: " + disabled +
                    "\nSkipped unidentified or ambiguous accounts: " + unresolved +
                    (removed > 0 ? "\nOlder transactions removed: " + removed : "");
        }
    }

    static long startOfDay(LocalDate date, ZoneId zone) {
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    static long oneMonthAgo() {
        ZoneId zone = ZoneId.systemDefault();
        return startOfDay(LocalDate.now(zone).minusMonths(1), zone);
    }

    static Long customStart(Context context) {
        android.content.SharedPreferences settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
        if (!"CUSTOM".equals(settings.getString("sms_lookback", "ALL"))) return null;
        String date = settings.getString("sms_custom_start", null);
        return date == null ? null : startOfDay(LocalDate.parse(date), ZoneId.systemDefault());
    }

    static long automaticStart(Context context) {
        long month = oneMonthAgo();
        Long custom = customStart(context);
        return custom == null ? month : Math.max(month, custom);
    }

    static Result run(Context context, Long since, boolean removeOlder, boolean automatic,
                      AtomicBoolean cancelled) {
        synchronized (SmsScan.class) {
            if (automatic && !context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getBoolean("automatic", false)) throw new CancellationException();
            String[] columns = {Telephony.Sms.ADDRESS, Telephony.Sms.DATE_SENT,
                    Telephony.Sms.DATE, Telephony.Sms.BODY};
            String selection = since == null ? null : "(date_sent > 0 AND date_sent >= ?) OR " +
                    "((date_sent IS NULL OR date_sent <= 0) AND date >= ?)";
            String[] args = since == null ? null : new String[]{since.toString(), since.toString()};
            try (Cursor cursor = context.getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI,
                    columns, selection, args, null);
                 LedgerDatabase database = new LedgerDatabase(context)) {
                if (cursor == null) throw new IllegalStateException("SMS inbox is unavailable.");
                Result result = scanCursor(database, cursor, since, removeOlder, cancelled);
                String summary = (automatic ? "Automatic scan" : "Manual scan") + " - " +
                        java.text.DateFormat.getDateTimeInstance().format(new java.util.Date()) +
                        "\n" + result.summary();
                if (!context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                        .putString("last_sms_scan", summary).commit()) {
                    throw new IllegalStateException("The scan completed, but its summary could not be saved.");
                }
                LedgerChanges.notifyChanged();
                return result;
            }
        }
    }

    static Result scanCursor(LedgerDatabase ledger, Cursor cursor, Long since, boolean removeOlder,
                             AtomicBoolean cancelled) {
        if (removeOlder && since == null) throw new IllegalArgumentException("A start date is required.");
        Result result = new Result();
        SQLiteDatabase db = ledger.getWritableDatabase();
        db.beginTransaction();
        try {
            if (removeOlder) result.removed = ledger.deleteTransactionsBefore(since);
            while (cursor.moveToNext()) {
                if (cancelled.get()) throw new CancellationException();
                long sent = cursor.getLong(1);
                long timestamp = sent > 0 ? sent : cursor.getLong(2);
                if (since != null && timestamp < since) continue;
                result.scanned++;
                switch (ledger.insert(cursor.getString(0), timestamp, cursor.getString(3))) {
                    case INSERTED: result.imported++; break;
                    case DUPLICATE: result.duplicates++; break;
                    case IGNORED: result.ignored++; break;
                    case DISABLED: result.disabled++; break;
                    case AMBIGUOUS:
                    case UNIDENTIFIED: result.unresolved++; break;
                }
            }
            if (cancelled.get()) throw new CancellationException();
            result.recognizable = ledger.recognizeUnassignedAccounts(false);
            db.setTransactionSuccessful();
            return result;
        } finally {
            db.endTransaction();
        }
    }

    private SmsScan() {}
}
