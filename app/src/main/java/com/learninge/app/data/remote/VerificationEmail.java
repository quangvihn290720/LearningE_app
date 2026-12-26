package com.learninge.app.data.remote;

/**
 * Kết quả SendVerificationEmail.
 *
 * @param resendAfterSeconds phải chờ bấy nhiêu giây mới gửi lại được
 * @param codeTtlSeconds     mã hết hạn sau bấy nhiêu giây
 * @param alreadyVerified    true thì máy chủ không gửi gì vì email đã xác thực
 */
public record VerificationEmail(int resendAfterSeconds, int codeTtlSeconds, boolean alreadyVerified) {
}
