package com.example.smsledger;

import android.app.Activity;
import android.view.WindowManager;

final class Privacy {
    static void apply(Activity activity) {
        if (new LocalAccount(activity).blockScreenshots()) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private Privacy() {}
}
