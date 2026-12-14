package com.example.smsledger;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.view.View;

final class AppTheme {
    static String mode(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getString("theme", "system");
    }

    static void setMode(Context context, String mode) {
        if (!mode.equals("system") && !mode.equals("light") && !mode.equals("dark")) {
            throw new IllegalArgumentException("Invalid theme.");
        }
        if (!context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putString("theme", mode).commit()) {
            throw new IllegalStateException("Could not save theme.");
        }
    }

    static boolean dark(Context context) {
        String mode = mode(context);
        return mode.equals("dark") || (mode.equals("system") &&
                (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES);
    }

    static void apply(Activity activity) {
        boolean dark = dark(activity);
        activity.setTheme(dark ? R.style.DarkAppTheme : R.style.AppTheme);
    }

    static void applySplash(Activity activity) {
        activity.setTheme(dark(activity) ? R.style.DarkLaunchTheme : R.style.LaunchTheme);
    }

    static void systemBars(Activity activity) {
        boolean dark = dark(activity);
        activity.getWindow().setStatusBarColor(dark ? 0xff111c20 : activity.getColor(R.color.light_background));
        activity.getWindow().setNavigationBarColor(dark ? 0xff192a2f : activity.getColor(R.color.light_surface));
        int flags = dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!dark && android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        activity.getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private AppTheme() {}
}
