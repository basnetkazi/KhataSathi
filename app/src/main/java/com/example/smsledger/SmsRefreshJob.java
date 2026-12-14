package com.example.smsledger;

import android.Manifest;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SmsRefreshJob extends JobService {
    private static final int JOB_ID = 73102;
    private AtomicBoolean cancelled;

    static boolean schedule(Context context) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (context.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            scheduler.cancel(JOB_ID);
            return false;
        }
        for (JobInfo pending : scheduler.getAllPendingJobs()) {
            if (pending.getId() == JOB_ID) return true;
        }
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, SmsRefreshJob.class))
                .setPeriodic(15 * 60 * 1000L).setPersisted(true).build();
        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
    }

    static void cancel(Context context) {
        ((JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB_ID);
    }

    @Override public boolean onStartJob(JobParameters params) {
        AtomicBoolean stop = new AtomicBoolean();
        cancelled = stop;
        new Thread(() -> {
            try {
                SmsScan.run(getApplicationContext(), SmsScan.automaticStart(getApplicationContext()), false, true, stop);
            } catch (CancellationException ignored) {
                // Android stopped the job or automatic SMS was disabled.
            } catch (RuntimeException e) {
                Log.e("SmsLedger", "Automatic SMS scan failed", e);
                boolean saved = getSharedPreferences("settings", MODE_PRIVATE).edit()
                        .putString("last_sms_scan", "Automatic scan failed. Check SMS permission and try Refresh SMS.")
                        .commit();
                if (!saved) Log.e("SmsLedger", "Could not save automatic scan failure.");
                LedgerChanges.notifyChanged();
            } finally {
                if (!stop.get()) jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (cancelled != null) cancelled.set(true);
        return true;
    }
}
