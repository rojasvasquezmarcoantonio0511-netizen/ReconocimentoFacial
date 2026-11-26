package com.example.reconocimentofacial;

import android.util.Base64;

import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class LoginAttemptPolicy {

    public static final int MAX_FAILED_ATTEMPTS = 3;
    public static final long LOCKOUT_DURATION_MS = 30_000L; // 30 segundos de bloqueo
    private static final int PBKDF2_ITERATIONS = 10_000;
    private static final int KEY_LENGTH_BITS = 256;

    private int failedAttempts;
    private long lockoutUntilMs;

    public LoginAttemptPolicy() {
        this(0, 0L);
    }

    public LoginAttemptPolicy(int failedAttempts, long lockoutUntilMs) {
        this.failedAttempts = Math.max(0, failedAttempts);
        this.lockoutUntilMs = Math.max(0L, lockoutUntilMs);
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public long getLockoutUntilMs() {
        return lockoutUntilMs;
    }

    public boolean isLockedOut(long nowMs) {
        if (lockoutUntilMs <= 0L) {
            return false;
        }
        if (nowMs >= lockoutUntilMs) {
            lockoutUntilMs = 0L;
            failedAttempts = 0;
            return false;
        }
        return true;
    }

    public long getRemainingLockSeconds(long nowMs) {
        if (!isLockedOut(nowMs)) {
            return 0L;
        }
        long diffMs = lockoutUntilMs - nowMs;
        return Math.max(1L, (diffMs + 999L) / 1000L);
    }

    public void recordFailedAttempt(long nowMs) {
        if (isLockedOut(nowMs)) {
            return;
        }
        failedAttempts++;
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            lockoutUntilMs = nowMs + LOCKOUT_DURATION_MS;
        }
    }

    public void recordSuccess() {
        failedAttempts = 0;
        lockoutUntilMs = 0L;
    }

    public static String generateSaltBase64() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.encodeToString(salt, Base64.NO_WRAP);
    }

    public static String hashPassword(String password, String saltBase64) {
        if (password == null || saltBase64 == null) {
            return "";
        }
        byte[] salt = Base64.decode(saltBase64, Base64.NO_WRAP);
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.encodeToString(hash, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Error generando hash de contraseña", e);
        } finally {
            spec.clearPassword();
        }
    }

    public static boolean verifyPassword(String candidatePassword, String saltBase64, String expectedHashBase64) {
        if (candidatePassword == null || saltBase64 == null || expectedHashBase64 == null || expectedHashBase64.isEmpty()) {
            return false;
        }
        String candidateHash = hashPassword(candidatePassword, saltBase64);
        byte[] a = Base64.decode(candidateHash, Base64.NO_WRAP);
        byte[] b = Base64.decode(expectedHashBase64, Base64.NO_WRAP);
        return Arrays.equals(a, b);
    }
}