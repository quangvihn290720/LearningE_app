package com.learninge.app.core;

/**
 * Mã lỗi Service trả cho giao diện.
 */
public enum ErrorCode {
    // Nghiệp vụ trên máy
    VALIDATION,
    WRONG_PASSWORD,
    SAME_PASSWORD,
    NOT_FOUND,
    DUPLICATE,
    READ_ONLY,
    NOTHING_TO_STUDY,
    FILE_TOO_LARGE,
    FILE_FORMAT,
    NO_VALID_ROWS,
    IO,
    DB,
    TTS_UNAVAILABLE,
    PERMISSION_DENIED,
    TIME_UP,

    // Mạng và server
    NETWORK_OFFLINE,
    NETWORK_TIMEOUT,
    SERVER_UNAVAILABLE,
    UNAUTHENTICATED,
    INVALID_CREDENTIALS,
    INVALID_SECURITY_ANSWER,
    ACCOUNT_DELETED,
    ACCOUNT_LOCKED,
    RESET_LOCKED,
    RATE_LIMITED,
    EMAIL_TAKEN,
    NICKNAME_TAKEN,
    UPGRADE_REQUIRED,
    PAYLOAD_TOO_LARGE,
    BAD_RESPONSE,

    // Xác thực email và đăng nhập Google
    /** Tài khoản chưa xác thực email: Sync và Leaderboard từ chối. Không kết thúc phiên. */
    EMAIL_NOT_VERIFIED,
    INVALID_VERIFICATION_CODE,
    /** Mã hết hạn: cần gửi lại mã mới. */
    VERIFICATION_CODE_EXPIRED,
    GOOGLE_TOKEN_INVALID,
    /** Máy chủ chưa cấu hình đăng nhập Google. */
    GOOGLE_SIGN_IN_DISABLED,

    // Chống bot khi đăng ký
    /** Token Cloudflare Turnstile thiếu, hết hạn hoặc bị từ chối: cần lấy token mới. */
    TURNSTILE_FAILED
}
