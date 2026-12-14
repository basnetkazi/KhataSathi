package com.example.smsledger;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

final class PhoneScreenUnlock {
    static final int REQUEST = 201;

    interface Callback {
        void success();
        void error(String message);
    }

    static boolean available(Context context) {
        KeyguardManager manager = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return manager != null && manager.isDeviceSecure();
    }

    static void authenticate(Activity activity, Callback callback) {
        if (!available(activity)) {
            callback.error("Set a phone screen lock first, or use your KhataSathi password.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            prompt(activity, callback);
        } else {
            KeyguardManager manager = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            Intent intent = manager.createConfirmDeviceCredentialIntent("Unlock KhataSathi",
                    "Confirm your phone's screen lock");
            if (intent == null) {
                callback.error("Phone screen lock is unavailable. Use your KhataSathi password.");
            } else {
                activity.startActivityForResult(intent, REQUEST);
            }
        }
    }

    @TargetApi(30)
    private static void prompt(Activity activity, Callback callback) {
        new BiometricPrompt.Builder(activity)
                .setTitle("Unlock KhataSathi")
                .setSubtitle("Use your phone's screen lock")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG |
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(new CancellationSignal(), activity.getMainExecutor(),
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                                callback.success();
                            }
                            @Override public void onAuthenticationError(int code, CharSequence message) {
                                callback.error(message.toString());
                            }
                        });
    }

    private PhoneScreenUnlock() {}
}
