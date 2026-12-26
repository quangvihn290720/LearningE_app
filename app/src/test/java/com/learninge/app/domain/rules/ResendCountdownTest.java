package com.learninge.app.domain.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

public class ResendCountdownTest {
    private static final Clock START = Clock.fixed(Instant.parse("2026-12-26T08:00:00Z"), ZoneOffset.UTC);

    @Test
    public void after_countsDownToZero() {
        ResendCountdown countdown = ResendCountdown.after(60, START);
        assertEquals(60, countdown.secondsLeft(START));
        assertFalse(countdown.canResend(START));
        assertEquals(30, countdown.secondsLeft(later(30_000)));
        assertEquals(1, countdown.secondsLeft(later(59_001)));
        assertEquals(0, countdown.secondsLeft(later(60_000)));
        assertTrue(countdown.canResend(later(60_000)));
        assertTrue(countdown.canResend(later(3_600_000)));
    }

    @Test
    public void secondsLeft_roundsUp() {
        ResendCountdown countdown = ResendCountdown.after(10, START);
        assertEquals(10, countdown.secondsLeft(later(1)));
        assertEquals(9, countdown.secondsLeft(later(1_000)));
    }

    @Test
    public void zeroOrNegative_canResendNow() {
        assertTrue(ResendCountdown.after(0, START).canResend(START));
        assertTrue(ResendCountdown.after(-5, START).canResend(START));
        assertTrue(ResendCountdown.NONE.canResend(START));
        assertEquals(0, ResendCountdown.NONE.secondsLeft(START));
    }

    @Test
    public void wait_isCapped() {
        assertEquals(ResendCountdown.MAX_WAIT_SECONDS, ResendCountdown.after(1_000_000, START).secondsLeft(START));
        // Đồng hồ máy bị chỉnh lùi: vẫn không phải chờ quá giới hạn.
        ResendCountdown countdown = ResendCountdown.after(60, START);
        assertEquals(ResendCountdown.MAX_WAIT_SECONDS, countdown.secondsLeft(later(-86_400_000L)));
    }

    private static Clock later(long millis) {
        return Clock.offset(START, Duration.ofMillis(millis));
    }
}
