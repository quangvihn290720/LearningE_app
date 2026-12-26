package com.learninge.app.ui.auth;

import com.learninge.app.core.ErrorCode;

/**
 * Trạng thái màn Xác thực email.
 *
 * @param isBusy      đang gửi mã, kiểm tra mã hoặc đăng xuất
 * @param isDone      email đã xác thực, rời màn hình
 * @param isLoggedOut đã đăng xuất, về màn đăng nhập
 * @param error       lỗi gần nhất, null nếu không có
 * @param isSent      vừa gửi mã mới thành công
 */
record VerifyEmailState(boolean isBusy, boolean isDone, boolean isLoggedOut, ErrorCode error, boolean isSent) {
    static final VerifyEmailState IDLE = new VerifyEmailState(false, false, false, null, false);
    static final VerifyEmailState BUSY = new VerifyEmailState(true, false, false, null, false);
    static final VerifyEmailState DONE = new VerifyEmailState(false, true, false, null, false);
    static final VerifyEmailState LOGGED_OUT = new VerifyEmailState(false, false, true, null, false);
    static final VerifyEmailState SENT = new VerifyEmailState(false, false, false, null, true);

    static VerifyEmailState failed(ErrorCode error) {
        return new VerifyEmailState(false, false, false, error, false);
    }

    /** Lỗi hiện ngay dưới ô nhập mã thay vì ở thẻ lỗi. */
    boolean isCodeError() {
        return error == ErrorCode.VALIDATION || error == ErrorCode.INVALID_VERIFICATION_CODE;
    }
}
