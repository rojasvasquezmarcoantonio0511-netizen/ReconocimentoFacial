package com.example.reconocimentofacial;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class VerificationHistoryStore {

    private static final String PREFS_NAME = "verification_history_prefs";
    private static final String KEY_RECORDS = "records_json";
    private static final int MAX_RECORDS = 100;

    public static class AttemptRecord {
        public final String timestamp;
        public final boolean verified;
        public final boolean livenessPassed;
        public final String challengeName;
        public final float avgSim;
        public final float simFrontal;
        public final float simRight;
        public final float simLeft;
        public final float threshold;
        public final long latencyMs;

        public AttemptRecord(String timestamp,
                             boolean verified,
                             boolean livenessPassed,
                             String challengeName,
                             float avgSim,
                             float simFrontal,
                             float simRight,
                             float simLeft,
                             float threshold,
                             long latencyMs) {
            this.timestamp = timestamp;
            this.verified = verified;
            this.livenessPassed = livenessPassed;
            this.challengeName = challengeName;
            this.avgSim = avgSim;
            this.simFrontal = simFrontal;
            this.simRight = simRight;
            this.simLeft = simLeft;
            this.threshold = threshold;
            this.latencyMs = latencyMs;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("timestamp", timestamp);
            obj.put("verified", verified);
            obj.put("livenessPassed", livenessPassed);
            obj.put("challengeName", challengeName != null ? challengeName : "UNKNOWN");
            obj.put("avgSim", avgSim);
            obj.put("simFrontal", simFrontal);
            obj.put("simRight", simRight);
            obj.put("simLeft", simLeft);
            obj.put("threshold", threshold);
            obj.put("latencyMs", latencyMs);
            return obj;
        }

        public static AttemptRecord fromJson(JSONObject obj) {
            return new AttemptRecord(
                    obj.optString("timestamp", ""),
                    obj.optBoolean("verified", false),
                    obj.optBoolean("livenessPassed", false),
                    obj.optString("challengeName", "UNKNOWN"),
                    (float) obj.optDouble("avgSim", -1.0),
                    (float) obj.optDouble("simFrontal", -1.0),
                    (float) obj.optDouble("simRight", -1.0),
                    (float) obj.optDouble("simLeft", -1.0),
                    (float) obj.optDouble("threshold", 0.55),
                    obj.optLong("latencyMs", -1L)
            );
        }
    }

    private final SharedPreferences prefs;

    public VerificationHistoryStore(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void addAttempt(boolean verified,
                           boolean livenessPassed,
                           String challengeName,
                           float avgSim,
                           float simFrontal,
                           float simRight,
                           float simLeft,
                           float threshold,
                           long latencyMs) {
        String nowStr = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .format(new Date());

        AttemptRecord newRecord = new AttemptRecord(
                nowStr, verified, livenessPassed, challengeName,
                avgSim, simFrontal, simRight, simLeft, threshold, latencyMs
        );

        try {
            JSONArray current = loadArray();
            JSONArray updated = new JSONArray();
            updated.put(newRecord.toJson());

            for (int i = 0; i < current.length() && updated.length() < MAX_RECORDS; i++) {
                updated.put(current.getJSONObject(i));
            }

            prefs.edit().putString(KEY_RECORDS, updated.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public List<AttemptRecord> getAttempts() {
        List<AttemptRecord> list = new ArrayList<>();
        try {
            JSONArray array = loadArray();
            for (int i = 0; i < array.length(); i++) {
                list.add(AttemptRecord.fromJson(array.getJSONObject(i)));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    public void clearHistory() {
        prefs.edit().remove(KEY_RECORDS).apply();
    }

    private JSONArray loadArray() throws JSONException {
        String raw = prefs.getString(KEY_RECORDS, "[]");
        return new JSONArray(raw);
    }
}