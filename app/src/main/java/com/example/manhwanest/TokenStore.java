package com.example.manhwanest;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The AniList token, encrypted with a key that never leaves the Android Keystore. */
public final class TokenStore {
    private TokenStore() {}

    private static final String ALIAS = "anilist_token_key";
    private static final String ENCRYPTED = "token_enc";
    private static final String LEGACY = "token";

    private static String cachedBlob;
    private static String cachedToken;

    /** The token, or null when signed out. A plain-text token from older builds is converted. */
    public static synchronized String get(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE);
        String old = prefs.getString(LEGACY, null);
        if (old != null) {
            save(context, old);
            return old;
        }
        String blob = prefs.getString(ENCRYPTED, null);
        if (blob == null) return null;
        if (blob.equals(cachedBlob)) return cachedToken;
        try {
            String[] parts = blob.split(":");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            cachedToken = new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
                    StandardCharsets.UTF_8);
            cachedBlob = blob;
            return cachedToken;
        } catch (Exception e) {
            return null;   // unreadable key: the user signs in again
        }
    }

    /** Returns false when the token could not be encrypted; it is never stored in plain text. */
    public static synchronized boolean save(Context context, String token) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] data = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            String blob = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(data, Base64.NO_WRAP);
            context.getSharedPreferences("user", Context.MODE_PRIVATE).edit()
                    .putString(ENCRYPTED, blob).remove(LEGACY).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }
}
