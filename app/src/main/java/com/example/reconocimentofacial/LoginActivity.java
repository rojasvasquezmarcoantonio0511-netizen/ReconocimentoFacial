package com.example.reconocimentofacial;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";

    private EditText edtLoginUsername;
    private EditText edtLoginPassword;
    private Button btnLogin;
    private Button btnGoRegister;
    private TextView txtLoginStatus;

    private SecureStorageManager storageManager;
    private LoginAttemptPolicy attemptPolicy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        edtLoginUsername = findViewById(R.id.edtLoginUsername);
        edtLoginPassword = findViewById(R.id.edtLoginPassword);
        btnLogin = findViewById(R.id.btnLogin);
        btnGoRegister = findViewById(R.id.btnGoRegister);
        txtLoginStatus = findViewById(R.id.txtLoginStatus);

        storageManager = new SecureStorageManager(this);

        SecureStorageManager.UserRecord record = storageManager.getUserRecord();
        if (record != null) {
            attemptPolicy = new LoginAttemptPolicy(record.failedAttempts, record.lockoutUntilMs);
            if (edtLoginUsername != null && !TextUtils.isEmpty(record.username)) {
                edtLoginUsername.setText(record.username);
            }
        } else {
            attemptPolicy = new LoginAttemptPolicy();
        }

        refreshSessionStatus();

        if (btnLogin != null) {
            btnLogin.setOnClickListener(v -> handleLogin());
        }

        if (btnGoRegister != null) {
            btnGoRegister.setOnClickListener(v ->
                    startActivity(new Intent(LoginActivity.this, RegisterActivity.class)));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        SecureStorageManager.UserRecord record = storageManager.getUserRecord();
        if (record != null) {
            attemptPolicy = new LoginAttemptPolicy(record.failedAttempts, record.lockoutUntilMs);
        }
        refreshSessionStatus();
    }

    private void refreshSessionStatus() {
        String activeUser = storageManager.getActiveSessionUser();
        SecureStorageManager.UserRecord record = storageManager.getUserRecord();
        long now = SystemClock.elapsedRealtime();

        if (txtLoginStatus == null) return;

        if (record == null) {
            txtLoginStatus.setText("No hay usuario registrado. Crea uno con consentimiento.");
            return;
        }

        if (attemptPolicy.isLockedOut(now)) {
            long sec = attemptPolicy.getRemainingLockSeconds(now);
            txtLoginStatus.setText("Bloqueado por intentos fallidos. Espera " + sec + " s.");
            return;
        }

        if (activeUser != null && !activeUser.isEmpty()) {
            txtLoginStatus.setText("Sesión activa: " + activeUser);
        } else {
            txtLoginStatus.setText("Usuario registrado: " + record.username
                    + " · Intentos fallidos: " + attemptPolicy.getFailedAttempts());
        }
    }

    private void handleLogin() {
        long now = SystemClock.elapsedRealtime();
        if (attemptPolicy.isLockedOut(now)) {
            long sec = attemptPolicy.getRemainingLockSeconds(now);
            Toast.makeText(this, "Cuenta bloqueada. Reintenta en " + sec + " segundos", Toast.LENGTH_SHORT).show();
            refreshSessionStatus();
            return;
        }

        SecureStorageManager.UserRecord record = storageManager.getUserRecord();
        if (record == null) {
            Toast.makeText(this, "Primero debes registrarte", Toast.LENGTH_SHORT).show();
            return;
        }

        String inputUser = edtLoginUsername != null ? edtLoginUsername.getText().toString().trim() : "";
        String inputPass = edtLoginPassword != null ? edtLoginPassword.getText().toString() : "";

        boolean validUser = record.username.equals(inputUser);
        boolean validPass = LoginAttemptPolicy.verifyPassword(inputPass, record.passwordSalt, record.passwordHash);

        if (validUser && validPass) {
            attemptPolicy.recordSuccess();
            record.failedAttempts = 0;
            record.lockoutUntilMs = 0L;
            try {
                storageManager.saveUserRecord(record);
            } catch (Exception e) {
                Log.w(TAG, "Error actualizando estado tras login exitoso", e);
            }
            storageManager.setActiveSessionUser(record.username);

            Toast.makeText(this, "Bienvenido, " + record.username, Toast.LENGTH_SHORT).show();
            startActivity(new Intent(LoginActivity.this, MainActivity.class));
        } else {
            attemptPolicy.recordFailedAttempt(now);
            record.failedAttempts = attemptPolicy.getFailedAttempts();
            record.lockoutUntilMs = attemptPolicy.getLockoutUntilMs();
            try {
                storageManager.saveUserRecord(record);
            } catch (Exception e) {
                Log.w(TAG, "Error guardando intento fallido", e);
            }

            if (attemptPolicy.isLockedOut(now)) {
                long sec = attemptPolicy.getRemainingLockSeconds(now);
                Toast.makeText(this, "Demasiados intentos. Bloqueado por " + sec + " s", Toast.LENGTH_LONG).show();
            } else {
                int restantes = LoginAttemptPolicy.MAX_FAILED_ATTEMPTS - attemptPolicy.getFailedAttempts();
                Toast.makeText(this, "Credenciales inválidas. Intentos restantes: " + restantes, Toast.LENGTH_SHORT).show();
            }
            refreshSessionStatus();
        }
    }
}