package com.example.smsledger;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

final class BiometricUnlock {
    private static final String KEY = "khatasathi_biometric";

    interface Callback {
        void success();
        void error(String message);
    }

    static boolean available(Context context) {
        if (Build.VERSION.SDK_INT < 29) return false;
        BiometricManager manager = context.getSystemService(BiometricManager.class);
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= 30) {
            return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    == BiometricManager.BIOMETRIC_SUCCESS;
        }
        return manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
    }

    @TargetApi(29)
    static void authenticate(Activity activity, boolean setup, Callback callback) {
        if (!available(activity)) {
            callback.error("Strong biometrics are unavailable. Use your password instead.");
            return;
        }
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (setup) {
                if (store.containsAlias(KEY)) store.deleteEntry(KEY);
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(KEY,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setUserAuthenticationRequired(true)
                        .setInvalidatedByBiometricEnrollment(true);
                if (Build.VERSION.SDK_INT >= 30) {
                    spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
                }
                generator.init(spec.build());
                generator.generateKey();
            }
            SecretKey key = (SecretKey) store.getKey(KEY, null);
            if (key == null) {
                callback.error("Biometric unlock needs to be enabled again in Settings.");
                return;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle(setup ? "Enable biometric login" : "Unlock KhataSathi")
                    .setSubtitle("Confirm your enrolled biometric")
                    .setNegativeButton("Cancel", activity.getMainExecutor(), (dialog, which) -> {})
                    .build();
            prompt.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(),
                    activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            try {
                                Cipher authenticated = result.getCryptoObject() == null
                                        ? null : result.getCryptoObject().getCipher();
                                if (authenticated == null) {
                                    callback.error("Biometric verification did not complete.");
                                    return;
                                }
                                authenticated.doFinal(new byte[0]);
                                callback.success();
                            } catch (GeneralSecurityException e) {
                                android.util.Log.e("SmsLedger", "Biometric verification failed", e);
                                callback.error("Biometric verification failed. Use your password.");
                            }
                        }

                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            callback.error(message.toString());
                        }
                    });
        } catch (GeneralSecurityException | IOException e) {
            android.util.Log.e("SmsLedger", "Biometric key unavailable", e);
            callback.error("Biometric unlock is unavailable or has changed. Use your password and enable it again.");
        }
    }

    private BiometricUnlock() {}
}
