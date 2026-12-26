package com.learninge.app.domain.rules;

import java.time.Clock;

/**
 * Lúc được gửi lại mã xác thực email.
 *
 * @param availableAtMillis mốc epoch ms (đồng hồ của {@link Clock}) được gửi lại, 0 = gửi được ngay
 */
public record ResendCountdown(long availableAtMillis) {
    /** Gửi được ngay. */
    public static final ResendCountdown NONE = new ResendCountdown(0);
    /**
     * Chặn trên số giây chờ, để chỉnh lùi đồng hồ máy không khóa nút "Gửi lại mã" quá lâu. Server vẫn chặn
     * gửi quá sớm bằng RATE_LIMITED.
     */
    public static final long MAX_WAIT_SECONDS = 3_600;

    /**
     * Đếm ngược {@code seconds} giây tính từ bây giờ; số âm hoặc 0 = gửi được ngay.
     */
    public static ResendCountdown after(long seconds, Clock clock) {
        if (seconds <= 0) {
            return NONE;
        }
        return new ResendCountdown(clock.millis() + 1_000L * Math.min(seconds, MAX_WAIT_SECONDS));
    }

    /**
     * Số giây còn phải chờ, làm tròn lên; 0 = gửi được.
     */
    public long secondsLeft(Clock clock) {
        long millis = availableAtMillis - clock.millis();
        if (millis <= 0) {
            return 0;
        }
        return Math.min((millis + 999) / 1_000, MAX_WAIT_SECONDS);
    }

    public boolean canResend(Clock clock) {
        return secondsLeft(clock) == 0;
    }
}
