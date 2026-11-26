package com.example.reconocimentofacial;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LoginAttemptPolicyTest {

    private LoginAttemptPolicy policy;

    @Before
    public void setUp() {
        policy = new LoginAttemptPolicy();
    }

    @Test
    public void allowsLogin_initially() {
        assertFalse(policy.isLockedOut(10_000L));
        assertEquals(0, policy.getFailedAttempts());
        assertEquals(0L, policy.getRemainingLockSeconds(10_000L));
    }

    @Test
    public void locksAccount_afterMaxFailedAttempts() {
        long t0 = 10_000L;
        for (int i = 0; i < LoginAttemptPolicy.MAX_FAILED_ATTEMPTS; i++) {
            policy.recordFailedAttempt(t0 + i * 1_000L);
        }

        assertTrue(policy.isLockedOut(t0 + 5_000L));
        assertTrue(policy.getRemainingLockSeconds(t0 + 5_000L) > 0L);
    }

    @Test
    public void unlocks_afterLockoutDurationExpires() {
        long t0 = 10_000L;
        for (int i = 0; i < LoginAttemptPolicy.MAX_FAILED_ATTEMPTS; i++) {
            policy.recordFailedAttempt(t0);
        }

        long afterLockout = t0 + LoginAttemptPolicy.LOCKOUT_DURATION_MS + 1L;
        assertFalse(policy.isLockedOut(afterLockout));
        assertEquals(0, policy.getFailedAttempts());
    }

    @Test
    public void resetsState_onSuccessfulLogin() {
        long t0 = 10_000L;
        policy.recordFailedAttempt(t0);
        policy.recordFailedAttempt(t0 + 1_000L);
        assertEquals(2, policy.getFailedAttempts());

        policy.recordSuccess();

        assertFalse(policy.isLockedOut(t0 + 2_000L));
        assertEquals(0, policy.getFailedAttempts());
        assertEquals(0L, policy.getLockoutUntilMs());
    }
}