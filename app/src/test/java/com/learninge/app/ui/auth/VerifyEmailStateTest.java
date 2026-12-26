package com.learninge.app.ui.auth;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.learninge.app.core.ErrorCode;

import org.junit.Test;

public class VerifyEmailStateTest {

    @Test
    public void codeErrors_showAtField() {
        assertTrue(VerifyEmailState.failed(ErrorCode.VALIDATION).isCodeError());
        assertTrue(VerifyEmailState.failed(ErrorCode.INVALID_VERIFICATION_CODE).isCodeError());
        // Hết hạn, gửi quá sớm, mất mạng: hiện ở thẻ lỗi.
        assertFalse(VerifyEmailState.failed(ErrorCode.VERIFICATION_CODE_EXPIRED).isCodeError());
        assertFalse(VerifyEmailState.failed(ErrorCode.RATE_LIMITED).isCodeError());
        assertFalse(VerifyEmailState.failed(ErrorCode.NETWORK_OFFLINE).isCodeError());
        assertFalse(VerifyEmailState.IDLE.isCodeError());
    }

    @Test
    public void authFormDone_carriesVerification() {
        assertSame(AuthFormState.DONE, AuthFormState.done(false));
        assertTrue(AuthFormState.done(true).isDone());
        assertTrue(AuthFormState.done(true).needsVerification());
        assertFalse(AuthFormState.DONE.needsVerification());
    }
}
