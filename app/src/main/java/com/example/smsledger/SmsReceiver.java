package com.example.smsledger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.util.Log;

public final class SmsReceiver extends BroadcastReceiver {
    private static long generation;

    @Override public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        long receivedGeneration;
        synchronized (SmsReceiver.class) {
            if (!context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .getBoolean("automatic", false)) return;
            receivedGeneration = generation;
        }
        SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (messages == null || messages.length == 0) return;
        StringBuilder body = new StringBuilder();
        for (SmsMessage message : messages) body.append(message.getMessageBody());
        String sender = messages[0].getOriginatingAddress();
        long timestamp = messages[0].getTimestampMillis();
        PendingResult pending = goAsync();
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                recordIfEnabled(app, sender, timestamp, body.toString(), receivedGeneration);
            } catch (RuntimeException e) {
                Log.e("SmsLedger", "Could not save an incoming transaction", e);
            } finally {
                pending.finish();
            }
        }).start();
    }

    static void recordIfEnabled(Context app, String sender, long timestamp, String body, long receivedGeneration) {
        synchronized (SmsReceiver.class) {
            if (receivedGeneration != generation ||
                    !app.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("automatic", false)) return;
            recordIncoming(app, sender, timestamp, body);
        }
    }

    static synchronized void invalidatePending() {
        generation++;
    }

    static void recordIncoming(Context app, String sender, long timestamp, String body) {
        Long customStart = SmsScan.customStart(app);
        if (customStart != null && timestamp < customStart) return;
        try (LedgerDatabase database = new LedgerDatabase(app)) {
            LedgerDatabase.ImportResult result = database.insert(sender, timestamp, body);
            if (result == LedgerDatabase.ImportResult.INSERTED) LedgerChanges.notifyChanged();
            if (result == LedgerDatabase.ImportResult.AMBIGUOUS ||
                    result == LedgerDatabase.ImportResult.UNIDENTIFIED) {
                Log.i("SmsLedger", "Incoming transaction skipped: account could not be identified unambiguously.");
                synchronized (SmsReceiver.class) {
                    android.content.SharedPreferences settings =
                            app.getSharedPreferences("settings", Context.MODE_PRIVATE);
                    settings.edit().putLong("unresolved_sms_skipped",
                            settings.getLong("unresolved_sms_skipped", 0) + 1).apply();
                }
            }
        }
    }
}
