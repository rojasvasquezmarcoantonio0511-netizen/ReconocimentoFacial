package com.example.reconocimentofacial;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class LivenessEvaluatorTest {

    @Test
    public void startsIncomplete_withPromptAndInstruction() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.BLINK_THEN_RIGHT);

        assertEquals(LivenessEvaluator.ChallengeType.BLINK_THEN_RIGHT, evaluator.getCurrentChallenge());
        assertFalse(evaluator.isStep1Completed());
        assertFalse(evaluator.isStep2Completed());
        assertFalse(evaluator.isChallengeCompleted());
        assertNotNull(evaluator.getStatusInstruction());
        assertTrue(evaluator.getStatusInstruction().contains("[Falta paso 1]"));
    }

    @Test
    public void staticFace_doesNotCompleteChallenge() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.TURN_RIGHT_THEN_SMILE);
        long t0 = 1_000L;

        for (int i = 0; i < 6; i++) {
            evaluator.update(0f, 0.90f, 0.90f, 0.05f, t0 + i * 200L);
        }

        assertFalse(evaluator.isChallengeCompleted());
        assertEquals(0, evaluator.getDynamicSampleCount());
    }

    @Test
    public void blinkThenRight_completesStep1AndStep2InOrder() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.BLINK_THEN_RIGHT);
        long t0 = 10_000L;

        // Paso 1: cerrar ojos (< 0.25f) y luego abrirlos (>= 0.65f) dentro de 2500 ms
        assertFalse(evaluator.update(0f, 0.10f, 0.10f, 0.10f, t0));
        assertFalse(evaluator.isStep1Completed());

        assertFalse(evaluator.update(0f, 0.85f, 0.85f, 0.10f, t0 + 300L));
        assertTrue(evaluator.isStep1Completed());
        assertFalse(evaluator.isStep2Completed());
        assertTrue(evaluator.getStatusInstruction().contains("[Paso 1 listo · Falta paso 2]"));

        // Paso 2: girar a la derecha (yaw >= 20f)
        boolean completed = evaluator.update(25f, 0.85f, 0.85f, 0.10f, t0 + 600L);
        assertTrue(completed);
        assertTrue(evaluator.isStep2Completed());
        assertTrue(evaluator.isChallengeCompleted());
        assertEquals("Liveness completado", evaluator.getStatusInstruction());
        assertTrue(evaluator.getDynamicSampleCount() > 0);
    }

    @Test
    public void step2BeforeStep1_doesNotCompleteChallenge() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.TURN_RIGHT_THEN_SMILE);
        long t0 = 5_000L;

        // Sonríe (>= 0.70f) antes de girar a la derecha (>= 20f)
        evaluator.update(0f, 0.90f, 0.90f, 0.90f, t0);
        assertFalse(evaluator.isStep1Completed());
        assertFalse(evaluator.isStep2Completed());
        assertFalse(evaluator.isChallengeCompleted());
    }

    @Test
    public void slowBlinkBeyondMaxDuration_doesNotCountAsBlink() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.BLINK_THEN_LEFT);
        long t0 = 20_000L;

        // Ojos cerrados en t0 y abiertos después de 3000 ms (> 2500 ms)
        evaluator.update(0f, 0.10f, 0.10f, 0.10f, t0);
        evaluator.update(0f, 0.85f, 0.85f, 0.10f, t0 + 3_000L);

        assertFalse(evaluator.isStep1Completed());
        assertFalse(evaluator.isChallengeCompleted());
    }

    @Test
    public void resetState_clearsProgressWhileKeepingChallenge() {
        LivenessEvaluator evaluator = new LivenessEvaluator(LivenessEvaluator.ChallengeType.TURN_LEFT_THEN_BLINK);
        long t0 = 1_000L;

        // Completa paso 1: girar a la izquierda (yaw <= -20f)
        evaluator.update(-25f, 0.90f, 0.90f, 0.10f, t0);
        assertTrue(evaluator.isStep1Completed());

        evaluator.resetState();
        assertEquals(LivenessEvaluator.ChallengeType.TURN_LEFT_THEN_BLINK, evaluator.getCurrentChallenge());
        assertFalse(evaluator.isStep1Completed());
        assertFalse(evaluator.isChallengeCompleted());
        assertEquals(0, evaluator.getDynamicSampleCount());
    }
}