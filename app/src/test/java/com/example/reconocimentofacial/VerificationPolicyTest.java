package com.example.reconocimentofacial;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VerificationPolicyTest {

    private static final float COSINE_THRESHOLD = 0.55f;
    private static final float MIN_FRONTAL_SIMILARITY = 0.48f;

    private static float averageOfThree(float a, float b, float c) {
        return (a + b + c) / 3f;
    }

    private static boolean shouldVerify(boolean hasReference,
                                        boolean livenessPassed,
                                        float simFrontal,
                                        float simRight,
                                        float simLeft) {
        if (!hasReference || !livenessPassed) {
            return false;
        }
        float avg = averageOfThree(simFrontal, simRight, simLeft);
        return simFrontal >= MIN_FRONTAL_SIMILARITY && avg >= COSINE_THRESHOLD;
    }

    @Test
    public void verifies_whenAllConditionsAndThresholdsAreMet() {
        boolean result = shouldVerify(true, true, 0.68f, 0.56f, 0.54f);
        assertTrue(result);
    }

    @Test
    public void rejects_whenAverageIsBelowThreshold() {
        // Promedio: (0.52 + 0.50 + 0.48) / 3 = 0.50 < 0.55
        boolean result = shouldVerify(true, true, 0.52f, 0.50f, 0.48f);
        assertFalse(result);
    }

    @Test
    public void rejects_whenFrontalIsBelowMinimumEvenIfAveragePasses() {
        // Frontal 0.45 < 0.48 aunque promedio sea (0.45 + 0.65 + 0.65) / 3 = 0.583 >= 0.55
        boolean result = shouldVerify(true, true, 0.45f, 0.65f, 0.65f);
        assertFalse(result);
    }

    @Test
    public void rejects_whenLivenessIsNotCompleted() {
        boolean result = shouldVerify(true, false, 0.80f, 0.75f, 0.72f);
        assertFalse(result);
    }

    @Test
    public void rejects_whenReferenceIsMissing() {
        boolean result = shouldVerify(false, true, 0.85f, 0.80f, 0.80f);
        assertFalse(result);
    }

    @Test
    public void cosineSimilarityBounds_neverExceedOne() {
        float[] a = {1f, 2f, 3f};
        float[] b = {1f, 2f, 3f};
        float sim = FaceEmbeddingEngine.cosineSimilarity(a, b);
        assertEquals(1.0f, sim, 1e-5f);
        assertTrue(sim <= 1.0f);
    }
    @Test
    public void cosineSimilarity_orthogonalVectors_returnsZero() {
        float[] a = {1f, 0f, 0f};
        float[] b = {0f, 1f, 0f};
        assertEquals(0.0f, FaceEmbeddingEngine.cosineSimilarity(a, b), 1e-5f);
    }

    @Test
    public void cosineSimilarity_oppositeVectors_returnsNegativeOne() {
        float[] a = {1f, -2f};
        float[] b = {-1f, 2f};
        assertEquals(-1.0f, FaceEmbeddingEngine.cosineSimilarity(a, b), 1e-5f);
    }
}