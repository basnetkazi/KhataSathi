package com.example.smsledger;

import android.content.Context;
import android.content.SharedPreferences;

final class LedgerReset {
    static void resetApp(Context context, LedgerDatabase database) {
        reset(context, database);
        if (!context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().clear().commit()) {
            throw new IllegalStateException("The ledger was reset, but appearance settings could not be cleared. " +
                    "Your local login was kept.");
        }
        try {
            new LocalAccount(context).removeForReset();
        } catch (IllegalStateException e) {
            throw new IllegalStateException("The ledger was reset, but the local login could not be removed. " +
                    "Restart the app and check its status.", e);
        }
    }

    static void reset(Context context, LedgerDatabase database) {
        synchronized (SmsScan.class) {
            synchronized (SmsReceiver.class) {
                SharedPreferences settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
                if (!settings.edit().putBoolean("automatic", false).commit()) {
                    throw new IllegalStateException("Could not disable automatic SMS. The ledger was not reset.");
                }
                SmsRefreshJob.cancel(context);
                SmsReceiver.invalidatePending();
                try {
                    database.reset();
                } catch (RuntimeException e) {
                    throw new IllegalStateException("Could not reset the ledger. Automatic SMS was turned off.", e);
                }
                if (!settings.edit().clear().commit()) {
                    throw new IllegalStateException("The ledger was reset, but some settings could not be cleared. " +
                            "Automatic SMS is off.");
                }
            }
        }
    }

    private LedgerReset() {}
}
