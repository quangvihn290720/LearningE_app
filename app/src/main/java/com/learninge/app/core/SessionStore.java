package com.learninge.app.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Người dùng cục bộ đang đăng nhập. Token nằm ở {@code data.remote.TokenStore}.
 */
public final class SessionStore {
    public static final long NO_USER = -1;

    private static final String FILE = "session";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_IS_GUEST = "is_guest";
    /** DeleteAccount: id cần xoá lại dữ liệu cục bộ khi lần xoá trước đó lỗi. */
    private static final String KEY_CLEANUP_PENDING = "cleanup_pending_user_id";
    // Cờ của tài khoản theo máy chủ, kèm id người dùng cục bộ. Không lưu trong CSDL để không đổi lược đồ.
    private static final String KEY_EMAIL_VERIFIED = "email_verified_";
    private static final String KEY_HAS_PASSWORD = "has_password_";
    private static final String KEY_GOOGLE_LINKED = "google_linked_";
    /** Mốc epoch ms được gửi lại mã xác thực email. */
    private static final String KEY_RESEND_AT = "verify_resend_at_";

    private final Context context;

    public SessionStore(Context context) {
        this.context = context.getApplicationContext();
    }

    public long userId() {
        return prefs().getLong(KEY_USER_ID, NO_USER);
    }

    public boolean isSignedIn() {
        return userId() != NO_USER && !isGuest();
    }

    public boolean isGuest() {
        return prefs().getBoolean(KEY_IS_GUEST, false);
    }

    public boolean hasSession() {
        return userId() != NO_USER;
    }

    public void signIn(long userId) {
        prefs().edit().putLong(KEY_USER_ID, userId).putBoolean(KEY_IS_GUEST, false).apply();
    }

    public void enterGuest(long guestUserId) {
        prefs().edit().putLong(KEY_USER_ID, guestUserId).putBoolean(KEY_IS_GUEST, true).apply();
    }

    public void signOut() {
        long userId = userId();
        SharedPreferences.Editor editor = prefs().edit().remove(KEY_USER_ID).remove(KEY_IS_GUEST);
        if (userId != NO_USER) {
            editor.remove(KEY_EMAIL_VERIFIED + userId).remove(KEY_HAS_PASSWORD + userId)
                    .remove(KEY_GOOGLE_LINKED + userId).remove(KEY_RESEND_AT + userId);
        }
        editor.apply();
    }

    /**
     * Lưu cờ tài khoản máy chủ trả. Gọi trước {@link #signIn} để màn hình khởi động đọc được ngay.
     */
    public void saveAccountFlags(long userId, boolean emailVerified, boolean hasPassword, boolean googleLinked) {
        prefs().edit()
                .putBoolean(KEY_EMAIL_VERIFIED + userId, emailVerified)
                .putBoolean(KEY_HAS_PASSWORD + userId, hasPassword)
                .putBoolean(KEY_GOOGLE_LINKED + userId, googleLinked)
                .apply();
    }

    /**
     * Mặc định true: tài khoản đăng nhập trước khi có xác thực email không bị chặn ở máy; nếu server yêu cầu thì
     * trả EMAIL_NOT_VERIFIED và cờ được hạ xuống.
     */
    public boolean isEmailVerified() {
        return prefs().getBoolean(KEY_EMAIL_VERIFIED + userId(), true);
    }

    public void setEmailVerified(boolean verified) {
        long userId = userId();
        if (userId != NO_USER) {
            prefs().edit().putBoolean(KEY_EMAIL_VERIFIED + userId, verified).apply();
        }
    }

    /**
     * Đã đăng nhập tài khoản (không phải Khách) mà email chưa xác thực.
     */
    public boolean needsEmailVerification() {
        return isSignedIn() && !isEmailVerified();
    }

    /** false: tài khoản chỉ có Google, không đổi mật khẩu được, xoá tài khoản bằng Google. */
    public boolean hasPassword() {
        return prefs().getBoolean(KEY_HAS_PASSWORD + userId(), true);
    }

    public boolean isGoogleLinked() {
        return prefs().getBoolean(KEY_GOOGLE_LINKED + userId(), false);
    }

    /** Mốc epoch ms được gửi lại mã xác thực email, 0 = gửi được ngay. */
    public long resendAvailableAt() {
        return prefs().getLong(KEY_RESEND_AT + userId(), 0);
    }

    public void setResendAvailableAt(long epochMillis) {
        long userId = userId();
        if (userId != NO_USER) {
            prefs().edit().putLong(KEY_RESEND_AT + userId, epochMillis).apply();
        }
    }

    public void markCleanupPending(long userId) {
        prefs().edit().putLong(KEY_CLEANUP_PENDING, userId).apply();
    }

    public long cleanupPendingUserId() {
        return prefs().getLong(KEY_CLEANUP_PENDING, NO_USER);
    }

    public void clearCleanupPending() {
        prefs().edit().remove(KEY_CLEANUP_PENDING).apply();
    }

    public boolean isLearnMapMode() {
        return prefs().getBoolean("learn_map_mode_" + userId(), false);
    }

    public void setLearnMapMode(boolean isMap) {
        prefs().edit().putBoolean("learn_map_mode_" + userId(), isMap).apply();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
