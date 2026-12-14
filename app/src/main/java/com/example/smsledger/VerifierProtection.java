package com.example.smsledger;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class VerifierProtection {
    private static final String KEY = "khatasathi_account_verifier";

    static final class Protected {
        final byte[] ciphertext;
        final byte[] iv;
        Protected(byte[] ciphertext, byte[] iv) {
            this.ciphertext = ciphertext;
            this.iv = iv;
        }
    }

    static Protected encrypt(byte[] verifier) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            return new Protected(cipher.doFinal(verifier), cipher.getIV());
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Could not protect the local login with Android Keystore.", e);
        }
    }

    static byte[] decrypt(byte[] ciphertext, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, iv));
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("The protected local login is unavailable on this device.", e);
        }
    }

    private static synchronized SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY)) {
            if (!create) throw new GeneralSecurityException("Verifier key is missing.");
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            return generator.generateKey();
        }
        SecretKey existing = (SecretKey) store.getKey(KEY, null);
        if (existing == null) throw new GeneralSecurityException("Verifier key is unavailable.");
        return existing;
    }

    private VerifierProtection() {}
}
