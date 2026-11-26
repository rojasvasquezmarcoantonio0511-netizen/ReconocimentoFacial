package com.example.reconocimentofacial;

import java.util.Random;

public class LivenessEvaluator {

    public enum ChallengeType {
        BLINK_THEN_RIGHT(
                "Paso 1: Parpadea · Paso 2: Gira a la derecha (≥ 20°)"
        ),
        BLINK_THEN_LEFT(
                "Paso 1: Parpadea · Paso 2: Gira a la izquierda (≤ -20°)"
        ),
        TURN_LEFT_THEN_BLINK(
                "Paso 1: Gira a la izquierda (≤ -20°) · Paso 2: Parpadea"
        ),
        TURN_RIGHT_THEN_SMILE(
                "Paso 1: Gira a la derecha (≥ 20°) · Paso 2: Sonríe"
        );

        public final String prompt;

        ChallengeType(String prompt) {
            this.prompt = prompt;
        }
    }

    private static final float EYE_CLOSED_THRESHOLD = 0.25f;
    private static final float EYE_OPEN_THRESHOLD = 0.65f;
    private static final float HEAD_YAW_THRESHOLD = 20f;
    private static final float SMILE_THRESHOLD = 0.70f;
    private static final long MAX_BLINK_DURATION_MS = 2500L;

    private ChallengeType currentChallenge;
    private boolean step1Completed = false;
    private boolean step2Completed = false;

    private boolean eyesClosedDetected = false;
    private long eyesClosedTimestampMs = 0L;

    private Float lastYaw = null;
    private Float lastLeftEye = null;
    private Float lastRightEye = null;
    private int dynamicSampleCount = 0;

    public LivenessEvaluator() {
        resetWithRandomChallenge(new Random());
    }

    public LivenessEvaluator(ChallengeType fixedChallenge) {
        this.currentChallenge = fixedChallenge;
        resetState();
    }

    public void resetWithRandomChallenge(Random random) {
        ChallengeType[] values = ChallengeType.values();
        this.currentChallenge = values[random.nextInt(values.length)];
        resetState();
    }

    public void resetState() {
        this.step1Completed = false;
        this.step2Completed = false;
        this.eyesClosedDetected = false;
        this.eyesClosedTimestampMs = 0L;
        this.lastYaw = null;
        this.lastLeftEye = null;
        this.lastRightEye = null;
        this.dynamicSampleCount = 0;
    }

    public ChallengeType getCurrentChallenge() {
        return currentChallenge;
    }

    public boolean isStep1Completed() {
        return step1Completed;
    }

    public boolean isStep2Completed() {
        return step2Completed;
    }

    public boolean isChallengeCompleted() {
        return step1Completed && step2Completed;
    }

    public String getStatusInstruction() {
        if (isChallengeCompleted()) {
            return "Liveness completado";
        }
        String base = currentChallenge.prompt;
        if (!step1Completed) {
            return base + " [Falta paso 1]";
        }
        return base + " [Paso 1 listo · Falta paso 2]";
    }

    public boolean update(float yaw,
                          Float leftEyeOpenProb,
                          Float rightEyeOpenProb,
                          Float smilingProb,
                          long nowMs) {
        if (isChallengeCompleted()) {
            return true;
        }

        if (hasMeaningfulMotion(yaw, leftEyeOpenProb, rightEyeOpenProb)) {
            dynamicSampleCount++;
        }

        lastYaw = yaw;
        lastLeftEye = leftEyeOpenProb;
        lastRightEye = rightEyeOpenProb;

        switch (currentChallenge) {
            case BLINK_THEN_RIGHT:
                if (!step1Completed && detectBlink(leftEyeOpenProb, rightEyeOpenProb, nowMs)) {
                    step1Completed = true;
                } else if (step1Completed && yaw >= HEAD_YAW_THRESHOLD) {
                    step2Completed = true;
                }
                break;

            case BLINK_THEN_LEFT:
                if (!step1Completed && detectBlink(leftEyeOpenProb, rightEyeOpenProb, nowMs)) {
                    step1Completed = true;
                } else if (step1Completed && yaw <= -HEAD_YAW_THRESHOLD) {
                    step2Completed = true;
                }
                break;

            case TURN_LEFT_THEN_BLINK:
                if (!step1Completed && yaw <= -HEAD_YAW_THRESHOLD) {
                    step1Completed = true;
                } else if (step1Completed && detectBlink(leftEyeOpenProb, rightEyeOpenProb, nowMs)) {
                    step2Completed = true;
                }
                break;

            case TURN_RIGHT_THEN_SMILE:
                if (!step1Completed && yaw >= HEAD_YAW_THRESHOLD) {
                    step1Completed = true;
                } else if (step1Completed && smilingProb != null && smilingProb >= SMILE_THRESHOLD) {
                    step2Completed = true;
                }
                break;
        }

        return isChallengeCompleted();
    }

    private boolean detectBlink(Float leftEye, Float rightEye, long nowMs) {
        if (leftEye == null || rightEye == null) {
            return false;
        }

        if (leftEye < EYE_CLOSED_THRESHOLD && rightEye < EYE_CLOSED_THRESHOLD) {
            if (!eyesClosedDetected) {
                eyesClosedDetected = true;
                eyesClosedTimestampMs = nowMs;
            }
            return false;
        }

        if (eyesClosedDetected) {
            long elapsed = nowMs - eyesClosedTimestampMs;
            eyesClosedDetected = false;
            eyesClosedTimestampMs = 0L;
            return elapsed <= MAX_BLINK_DURATION_MS
                    && leftEye >= EYE_OPEN_THRESHOLD
                    && rightEye >= EYE_OPEN_THRESHOLD;
        }

        return false;
    }

    private boolean hasMeaningfulMotion(float yaw, Float leftEye, Float rightEye) {
        if (lastYaw != null && Math.abs(yaw - lastYaw) >= 2.0f) {
            return true;
        }
        if (leftEye != null && lastLeftEye != null && Math.abs(leftEye - lastLeftEye) >= 0.08f) {
            return true;
        }
        if (rightEye != null && lastRightEye != null && Math.abs(rightEye - lastRightEye) >= 0.08f) {
            return true;
        }
        return false;
    }

    public int getDynamicSampleCount() {
        return dynamicSampleCount;
    }
}