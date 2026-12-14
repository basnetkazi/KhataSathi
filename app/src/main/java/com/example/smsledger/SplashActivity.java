package com.example.smsledger;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;

public final class SplashActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable openLedger = () -> {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    };

    @Override public void onCreate(Bundle state) {
        AppTheme.applySplash(this);
        super.onCreate(state);
        setContentView(R.layout.activity_splash);
        AppTheme.systemBars(this);
        if (AppTheme.dark(this)) {
            findViewById(R.id.splash_root).setBackgroundColor(0xff111c20);
            ((android.widget.TextView) findViewById(R.id.splash_title)).setTextColor(0xffe6f1ef);
            ((android.widget.TextView) findViewById(R.id.splash_tagline)).setTextColor(0xffadc3c3);
            ((android.widget.TextView) findViewById(R.id.splash_developer)).setTextColor(0xffe6f1ef);
            ((android.widget.TextView) findViewById(R.id.splash_copyright)).setTextColor(0xffadc3c3);
        }
        findViewById(R.id.splash_root).setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
    }

    @Override protected void onResume() {
        super.onResume();
        handler.postDelayed(openLedger, 1500);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(openLedger);
        super.onPause();
    }
}
