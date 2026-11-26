package com.example.reconocimentofacial;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HistoryActivity extends AppCompatActivity {

    private VerificationHistoryStore historyStore;
    private ListView listAttempts;
    private TextView txtSummary;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        historyStore = new VerificationHistoryStore(this);
        listAttempts = findViewById(R.id.listAttempts);
        txtSummary = findViewById(R.id.txtHistorySummary);

        Button btnClear = findViewById(R.id.btnClearHistory);
        if (btnClear != null) {
            btnClear.setOnClickListener(v -> {
                historyStore.clearHistory();
                renderHistory();
                Toast.makeText(this, "Historial limpiado", Toast.LENGTH_SHORT).show();
            });
        }

        Button btnBack = findViewById(R.id.btnBackFromHistory);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        renderHistory();
    }

    private void renderHistory() {
        List<VerificationHistoryStore.AttemptRecord> records = historyStore.getAttempts();
        int total = records.size();
        int accepted = 0;
        long sumLatency = 0;
        int latencyCount = 0;

        for (VerificationHistoryStore.AttemptRecord r : records) {
            if (r.verified) {
                accepted++;
            }
            if (r.latencyMs >= 0) {
                sumLatency += r.latencyMs;
                latencyCount++;
            }
        }

        long avgLatency = latencyCount > 0 ? (sumLatency / latencyCount) : 0;

        if (txtSummary != null) {
            txtSummary.setText(String.format(
                    Locale.US,
                    "Total: %d · Aceptados: %d · Rechazados: %d\nLatencia promedio: %d ms",
                    total, accepted, total - accepted, avgLatency
            ));
        }

        List<String> items = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            VerificationHistoryStore.AttemptRecord r = records.get(i);
            String latencyText = r.latencyMs >= 0 ? (r.latencyMs + " ms") : "N/A";
            items.add(String.format(
                    Locale.US,
                    "#%d [%s] %s · Prom: %.2f (Umbral %.2f)\nF: %.2f | D: %.2f | I: %.2f · Liveness: %s (%s) · %s",
                    total - i,
                    r.timestamp,
                    r.verified ? "VERIFICADO" : "NO VERIFICADO",
                    r.avgSim,
                    r.threshold,
                    r.simFrontal,
                    r.simRight,
                    r.simLeft,
                    r.livenessPassed ? "OK" : "NO",
                    r.challengeName,
                    latencyText
            ));
        }

        if (listAttempts != null) {
            ArrayAdapter<String> adapter = new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_list_item_1,
                    items
            );
            listAttempts.setAdapter(adapter);
        }
    }
}