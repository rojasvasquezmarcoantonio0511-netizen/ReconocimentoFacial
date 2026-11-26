package com.example.reconocimentofacial;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

public class ResultActivity extends AppCompatActivity {

    public static final String EXTRA_HAS_REFERENCE = "extra_has_reference";
    public static final String EXTRA_VERIFIED = "extra_verified";
    public static final String EXTRA_LIVENESS_PASSED = "extra_liveness_passed";
    public static final String EXTRA_CHALLENGE_NAME = "extra_challenge_name";
    public static final String EXTRA_AVG_SIM = "extra_avg_sim";
    public static final String EXTRA_THRESHOLD = "extra_threshold";
    public static final String EXTRA_SIM_FRONTAL = "extra_sim_frontal";
    public static final String EXTRA_SIM_RIGHT = "extra_sim_right";
    public static final String EXTRA_SIM_LEFT = "extra_sim_left";
    public static final String EXTRA_LATENCY_MS = "extra_latency_ms";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_result);

        TextView txtResultDecision = findViewById(R.id.txtResultDecision);
        TextView txtResultAverage = findViewById(R.id.txtResultAverage);
        TextView txtResultLiveness = findViewById(R.id.txtResultLiveness);
        TextView txtResultPosesDetail = findViewById(R.id.txtResultPosesDetail);
        Button btnBackToMain = findViewById(R.id.btnBackToMainFromResult);
        Button btnRetry = findViewById(R.id.btnRetryVerification);

        Intent intent = getIntent();
        boolean hasReference = intent.getBooleanExtra(EXTRA_HAS_REFERENCE, false);
        boolean verified = intent.getBooleanExtra(EXTRA_VERIFIED, false);
        boolean livenessPassed = intent.getBooleanExtra(EXTRA_LIVENESS_PASSED, false);
        String challengeName = intent.getStringExtra(EXTRA_CHALLENGE_NAME);
        float avgSim = intent.getFloatExtra(EXTRA_AVG_SIM, 0f);
        float threshold = intent.getFloatExtra(EXTRA_THRESHOLD, 0.55f);
        float simFrontal = intent.getFloatExtra(EXTRA_SIM_FRONTAL, 0f);
        float simRight = intent.getFloatExtra(EXTRA_SIM_RIGHT, 0f);
        float simLeft = intent.getFloatExtra(EXTRA_SIM_LEFT, 0f);
        long latencyMs = intent.getLongExtra(EXTRA_LATENCY_MS, -1L);

        if (challengeName == null || challengeName.isEmpty()) {
            challengeName = "DESCONOCIDO";
        }

        if (!hasReference) {
            txtResultDecision.setText("INCOMPLETO");
            txtResultDecision.setTextColor(Color.parseColor("#FFEA00"));
            txtResultAverage.setText("Sin foto de referencia válida para comparar");
        } else if (verified) {
            txtResultDecision.setText("VERIFICADO");
            txtResultDecision.setTextColor(Color.parseColor("#00E676"));
            txtResultAverage.setText(String.format(
                    Locale.US,
                    "Promedio de similitud: %.2f (Umbral: %.2f)",
                    avgSim, threshold
            ));
        } else {
            txtResultDecision.setText("NO VERIFICADO");
            txtResultDecision.setTextColor(Color.parseColor("#FF5252"));
            txtResultAverage.setText(String.format(
                    Locale.US,
                    "Promedio de similitud: %.2f (Umbral: %.2f)",
                    avgSim, threshold
            ));
        }

        txtResultLiveness.setText(String.format(
                Locale.US,
                "Liveness (%s): %s",
                challengeName,
                livenessPassed ? "APROBADO" : "NO APROBADO"
        ));

        String latencyLabel = latencyMs >= 0 ? (latencyMs + " ms") : "N/A";
        txtResultPosesDetail.setText(String.format(
                Locale.US,
                "Frontal (F): %.2f\nLateral derecho (D): %.2f\nLateral izquierdo (I): %.2f\nLatencia: %s",
                simFrontal, simRight, simLeft, latencyLabel
        ));

        btnBackToMain.setOnClickListener(v -> {
            Intent backIntent = new Intent(ResultActivity.this, MainActivity.class);
            backIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(backIntent);
            finish();
        });

        btnRetry.setOnClickListener(v -> {
            startActivity(new Intent(ResultActivity.this, CameraActivity.class));
            finish();
        });

        if (savedInstanceState == null) {
            new VerificationHistoryStore(this).addAttempt(
                    verified,
                    livenessPassed,
                    challengeName,
                    avgSim,
                    simFrontal,
                    simRight,
                    simLeft,
                    threshold,
                    latencyMs
            );
        }
    }
}