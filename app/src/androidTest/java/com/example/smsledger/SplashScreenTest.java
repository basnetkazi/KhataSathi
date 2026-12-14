package com.example.smsledger;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SplashScreenTest {
    @Test public void launcherShowsBrandAndCreditThenOpensLedger() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        assertNotNull(launch);
        assertEquals(SplashActivity.class.getName(), launch.getComponent().getClassName());
        assertEquals(R.mipmap.ic_launcher, context.getApplicationInfo().icon);
        assertEquals("KhataSathi", context.getPackageManager()
                .getApplicationLabel(context.getApplicationInfo()).toString());
        Instrumentation.ActivityMonitor monitor =
                instrumentation.addMonitor(MainActivity.class.getName(), null, false);
        Activity main = null;
        LocalAccount.unlock();
        try (ActivityScenario<SplashActivity> scenario = ActivityScenario.launch(SplashActivity.class)) {
            scenario.onActivity(activity -> {
                assertNotNull(((ImageView) activity.findViewById(R.id.splash_logo)).getDrawable());
                assertNotNull(findText(activity.getWindow().getDecorView(), "KhataSathi"));
                assertNotNull(findText(activity.getWindow().getDecorView(), "YOUR BOOK KEEPING COMPANION"));
                assertEquals("KhataSathi logo",
                        activity.findViewById(R.id.splash_logo).getContentDescription().toString());
                assertEquals("Developed by Arun Basnet",
                        ((TextView) activity.findViewById(R.id.splash_developer)).getText().toString());
                assertEquals("\u00a9 2026 Arun Basnet. All rights reserved.",
                        ((TextView) activity.findViewById(R.id.splash_copyright)).getText().toString());
            });
            main = instrumentation.waitForMonitorWithTimeout(monitor, 5000);
            assertNotNull(main);
            Activity ledger = main;
            instrumentation.runOnMainSync(() -> {
                assertNotNull(findText(ledger.getWindow().getDecorView(), "KhataSathi"));
                assertNotNull(findText(ledger.getWindow().getDecorView(), "YOUR BOOK KEEPING COMPANION"));
                assertNotNull(findText(ledger.getWindow().getDecorView(), "Developed by Arun Basnet"));
            });
        } finally {
            instrumentation.removeMonitor(monitor);
            if (main != null) {
                Activity ledger = main;
                instrumentation.runOnMainSync(ledger::finish);
            }
            LocalAccount.lock();
        }
    }

    private static View findText(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = findText(group.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }
}
