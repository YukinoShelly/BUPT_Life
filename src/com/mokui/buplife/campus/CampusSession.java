package com.mokui.buplife.campus;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class CampusSession {
    private static final String PREFS = "mobile_jwgl";
    private static final String TOKEN_KEY = "token_ciphertext";
    private static final String TOKEN_IV = "token_iv";
    private static final String ACCOUNT = "account";
    private static final String NAME = "name";
    private static final String EXAMS = "exam_list";
    private static final String EXAMS_AT = "exam_synced_at";
    private static final String ALIAS = "buplife.mobile-jwgl.session";

    private CampusSession() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized String token(Context context) {
        SharedPreferences preferences = preferences(context);
        String ciphertext = preferences.getString(TOKEN_KEY, "");
        String iv = preferences.getString(TOKEN_IV, "");
        if (ciphertext.isEmpty() || iv.isEmpty()) {
            return "";
        }
        try {
            SecretKey key = key(false);
            if (key == null) {
                return "";
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.getDecoder().decode(iv)));
            byte[] plain = cipher.doFinal(Base64.getDecoder().decode(ciphertext));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IOException | IllegalArgumentException exception) {
            return "";
        }
    }

    static synchronized void save(Context context, String account, String name, String token)
            throws GeneralSecurityException, IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        String ciphertext = Base64.getEncoder().encodeToString(cipher.doFinal(token.getBytes(StandardCharsets.UTF_8)));
        String iv = Base64.getEncoder().encodeToString(cipher.getIV());
        SharedPreferences preferences = preferences(context);
        boolean changed = !account.equals(preferences.getString(ACCOUNT, ""));
        SharedPreferences.Editor editor = preferences.edit().putString(ACCOUNT, account)
                .putString(NAME, name).putString(TOKEN_KEY, ciphertext).putString(TOKEN_IV, iv);
        if (changed) {
            editor.remove(EXAMS).remove(EXAMS_AT);
        }
        if (!editor.commit()) {
            throw new IOException("School session could not be saved");
        }
    }

    static String displayName(Context context) {
        SharedPreferences preferences = preferences(context);
        return preferences.getString(NAME, "");
    }

    static String account(Context context) {
        return preferences(context).getString(ACCOUNT, "");
    }

    static synchronized void expire(Context context, String usedToken) {
        if (usedToken.equals(token(context))) {
            preferences(context).edit().remove(TOKEN_KEY).remove(TOKEN_IV).apply();
        }
    }

    static synchronized void signOut(Context context) {
        preferences(context).edit().clear().apply();
    }

    static synchronized boolean saveExams(Context context, String usedToken, List<CampusExam> exams)
            throws JSONException {
        if (usedToken.isEmpty() || !usedToken.equals(token(context))) {
            return false;
        }
        return preferences(context).edit().putString(EXAMS, CampusData.examCache(exams).toString())
                .putLong(EXAMS_AT, System.currentTimeMillis()).commit();
    }

    static List<CampusExam> cachedExams(Context context) {
        String cache = preferences(context).getString(EXAMS, "");
        if (cache.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return CampusData.exams(new JSONObject().put("data", new JSONArray(cache)));
        } catch (JSONException exception) {
            return Collections.emptyList();
        }
    }

    static long examsUpdated(Context context) {
        return preferences(context).getLong(EXAMS_AT, 0L);
    }

    private static SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        Key existing = keys.getKey(ALIAS, null);
        if (existing instanceof SecretKey) {
            return (SecretKey) existing;
        }
        if (!create) {
            return null;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }
}
