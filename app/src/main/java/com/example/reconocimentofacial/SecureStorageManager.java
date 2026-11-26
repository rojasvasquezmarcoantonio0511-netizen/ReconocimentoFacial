package com.example.reconocimentofacial;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class SecureStorageManager {

    private static final String PREFS_NAME = "face_verify_secure_prefs";
    private static final String KEY_ALIAS = "FaceVerifyAesKeyAlias";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private static final String FIELD_ENCRYPTED_PROFILE = "encrypted_profile_payload";
    private static final String FIELD_ACTIVE_SESSION = "active_session_user";

    private final SharedPreferences prefs;

    public static class UserRecord {
        public final String username;
        public final String passwordSalt;
        public final String passwordHash;
        public final boolean consentAccepted;
        public final long consentTimestampMs;
        public final float[] embeddingFrontal;
        public final float[] embeddingRight;
        public final float[] embeddingLeft;
        public int failedAttempts;
        public long lockoutUntilMs;

        public UserRecord(String username,
                          String passwordSalt,
                          String passwordHash,
                          boolean consentAccepted,
                          long consentTimestampMs,
                          float[] embeddingFrontal,
                          float[] embeddingRight,
                          float[] embeddingLeft,
                          int failedAttempts,
                          long lockoutUntilMs) {
            this.username = username;
            this.passwordSalt = passwordSalt;
            this.passwordHash = passwordHash;
            this.consentAccepted = consentAccepted;
            this.consentTimestampMs = consentTimestampMs;
            this.embeddingFrontal = embeddingFrontal;
            this.embeddingRight = embeddingRight;
            this.embeddingLeft = embeddingLeft;
            this.failedAttempts = failedAttempts;
            this.lockoutUntilMs = lockoutUntilMs;
        }
    }

    public SecureStorageManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean hasRegisteredUser() {
        return getUserRecord() != null;
    }

    public void setActiveSessionUser(String username) {
        prefs.edit().putString(FIELD_ACTIVE_SESSION, username).apply();
    }

    public String getActiveSessionUser() {
        return prefs.getString(FIELD_ACTIVE_SESSION, null);
    }

    public void clearActiveSession() {
        prefs.edit().remove(FIELD_ACTIVE_SESSION).apply();
    }

    public void saveUserRecord(UserRecord record) throws GeneralSecurityException, IOException, JSONException {
        JSONObject json = new JSONObject();
        json.put("username", record.username);
        json.put("passwordSalt", record.passwordSalt);
        json.put("passwordHash", record.passwordHash);
        json.put("consentAccepted", record.consentAccepted);
        json.put("consentTimestampMs", record.consentTimestampMs);
        json.put("failedAttempts", record.failedAttempts);
        json.put("lockoutUntilMs", record.lockoutUntilMs);
        json.put("embeddingFrontal", floatArrayToJson(record.embeddingFrontal));
        json.put("embeddingRight", floatArrayToJson(record.embeddingRight));
        json.put("embeddingLeft", floatArrayToJson(record.embeddingLeft));

        String encrypted = encryptString(json.toString());
        prefs.edit().putString(FIELD_ENCRYPTED_PROFILE, encrypted).apply();
    }

    public UserRecord getUserRecord() {
        String encrypted = prefs.getString(FIELD_ENCRYPTED_PROFILE, null);
        if (encrypted == null || encrypted.isEmpty()) {
            return null;
        }
        try {
            String plainJson = decryptString(encrypted);
            JSONObject json = new JSONObject(plainJson);
            return new UserRecord(
                    json.optString("username", ""),
                    json.optString("passwordSalt", ""),
                    json.optString("passwordHash", ""),
                    json.optBoolean("consentAccepted", false),
                    json.optLong("consentTimestampMs", 0L),
                    jsonToFloatArray(json.optJSONArray("embeddingFrontal")),
                    jsonToFloatArray(json.optJSONArray("embeddingRight")),
                    jsonToFloatArray(json.optJSONArray("embeddingLeft")),
                    json.optInt("failedAttempts", 0),
                    json.optLong("lockoutUntilMs", 0L)
            );
        } catch (Exception e) {
            return null;
        }
    }

    private SecretKey getOrCreateSecretKey() throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) keyStore.getEntry(KEY_ALIAS, null);
        if (entry != null) {
            return entry.getSecretKey();
        }

        KeyGenerator keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();

        keyGenerator.init(spec);
        return keyGenerator.generateKey();
    }

    private String encryptString(String plaintext) throws GeneralSecurityException, IOException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey());
        byte[] iv = cipher.getIV();
        byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

        byte[] combined = new byte[iv.length + cipherBytes.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(cipherBytes, 0, combined, iv.length, cipherBytes.length);

        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    private String decryptString(String encryptedBase64) throws GeneralSecurityException, IOException {
        byte[] combined = Base64.decode(encryptedBase64, Base64.NO_WRAP);
        if (combined.length <= 12) {
            throw new IllegalArgumentException("Datos cifrados inválidos");
        }
        byte[] iv = new byte[12];
        byte[] cipherBytes = new byte[combined.length - 12];
        System.arraycopy(combined, 0, iv, 0, 12);
        System.arraycopy(combined, 12, cipherBytes, 0, cipherBytes.length);

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec);
        byte[] plainBytes = cipher.doFinal(cipherBytes);
        return new String(plainBytes, StandardCharsets.UTF_8);
    }

    private static JSONArray floatArrayToJson(float[] values) throws JSONException {
        JSONArray array = new JSONArray();
        if (values != null) {
            for (float v : values) {
                array.put(v);
            }
        }
        return array;
    }

    private static float[] jsonToFloatArray(JSONArray array) {
        if (array == null || array.length() == 0) {
            return null;
        }
        float[] result = new float[array.length()];
        for (int i = 0; i < array.length(); i++) {
            result[i] = (float) array.optDouble(i, 0.0);
        }
        return result;
    }
}