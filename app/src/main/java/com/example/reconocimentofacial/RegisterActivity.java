package com.example.reconocimentofacial;

import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RegisterActivity extends AppCompatActivity {

    private static final String TAG = "RegisterActivity";
    private static final int DEFAULT_EMBEDDING_DIM = 192;

    private EditText edtUsername;
    private EditText edtPassword;
    private CheckBox chkConsent;
    private Button btnShowConsent;
    private Button btnRegisterUser;
    private TextView txtRegisterStatus;

    private SecureStorageManager storageManager;
    private ExecutorService executorService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        edtUsername = findViewById(R.id.edtUsername);
        edtPassword = findViewById(R.id.edtPassword);
        chkConsent = findViewById(R.id.chkConsent);
        btnShowConsent = findViewById(R.id.btnShowConsent);
        btnRegisterUser = findViewById(R.id.btnRegisterUser);
        txtRegisterStatus = findViewById(R.id.txtRegisterStatus);

        storageManager = new SecureStorageManager(this);
        executorService = Executors.newSingleThreadExecutor();

        if (btnShowConsent != null) {
            btnShowConsent.setOnClickListener(v -> showConsentDialog());
        }

        if (btnRegisterUser != null) {
            btnRegisterUser.setOnClickListener(v -> attemptRegistration());
        }
    }

    private void showConsentDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Consentimiento informado")
                .setMessage("Autorizo el procesamiento local de mi imagen facial y el almacenamiento "
                        + "cifrado de mis datos y tres vectores biométricos (embeddings) de referencia "
                        + "en este dispositivo con fines académicos de verificación 1:1.")
                .setPositiveButton("Aceptar", (dialog, which) -> {
                    if (chkConsent != null) {
                        chkConsent.setChecked(true);
                    }
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void attemptRegistration() {
        String username = edtUsername != null ? edtUsername.getText().toString().trim() : "";
        String password = edtPassword != null ? edtPassword.getText().toString() : "";
        boolean consent = chkConsent != null && chkConsent.isChecked();

        if (TextUtils.isEmpty(username)) {
            Toast.makeText(this, "Ingresa un nombre de usuario", Toast.LENGTH_SHORT).show();
            return;
        }
        if (password.length() < 4) {
            Toast.makeText(this, "Ingresa una contraseña de al menos 4 caracteres", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!consent) {
            Toast.makeText(this, "Debes aceptar el consentimiento informado", Toast.LENGTH_SHORT).show();
            return;
        }

        if (btnRegisterUser != null) {
            btnRegisterUser.setEnabled(false);
        }
        if (txtRegisterStatus != null) {
            txtRegisterStatus.setText("Cifrando credenciales, consentimiento y estructura de embeddings...");
        }

        executorService.execute(() -> {
            try {
                float[] embFrontal = new float[DEFAULT_EMBEDDING_DIM];
                float[] embRight = new float[DEFAULT_EMBEDDING_DIM];
                float[] embLeft = new float[DEFAULT_EMBEDDING_DIM];

                String salt = LoginAttemptPolicy.generateSaltBase64();
                String hash = LoginAttemptPolicy.hashPassword(password, salt);

                SecureStorageManager.UserRecord record = new SecureStorageManager.UserRecord(
                        username,
                        salt,
                        hash,
                        true,
                        System.currentTimeMillis(),
                        embFrontal,
                        embRight,
                        embLeft,
                        0,
                        0L
                );

                storageManager.saveUserRecord(record);
                storageManager.setActiveSessionUser(username);

                runOnUiThread(() -> {
                    if (btnRegisterUser != null) btnRegisterUser.setEnabled(true);
                    if (txtRegisterStatus != null) {
                        txtRegisterStatus.setText("✓ Registro guardado. La foto de referencia se carga después.");
                    }
                    Toast.makeText(this, "Registro completado. Ahora puedes continuar.", Toast.LENGTH_LONG).show();
                    finish();
                });
            } catch (Exception e) {
                Log.e(TAG, "Error guardando registro cifrado", e);
                runOnUiThread(() -> {
                    if (btnRegisterUser != null) btnRegisterUser.setEnabled(true);
                    if (txtRegisterStatus != null) {
                        txtRegisterStatus.setText("✗ Error al cifrar y guardar el registro");
                    }
                    Toast.makeText(this, "Error al guardar el registro", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (executorService != null) {
            executorService.shutdown();
            executorService = null;
        }
        super.onDestroy();
    }
}