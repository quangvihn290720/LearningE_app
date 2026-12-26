package com.learninge.app.ui.auth;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.data.model.User;
import com.learninge.app.data.remote.VerificationEmail;
import com.learninge.app.domain.AuthService;
import com.learninge.app.ui.common.BaseViewModel;

/**
 * Xác thực email: SendVerificationEmail gửi mã, VerifyEmail kiểm tra mã. Gọi máy chủ trên luồng {@code io}.
 */
public class VerifyEmailViewModel extends BaseViewModel {
    private final MutableLiveData<String> email = new MutableLiveData<>();
    /** Mốc epoch ms được gửi lại mã, 0 = gửi được ngay. */
    private final MutableLiveData<Long> resendAt = new MutableLiveData<>(0L);
    private final MutableLiveData<VerifyEmailState> state = new MutableLiveData<>(VerifyEmailState.IDLE);
    private boolean isStarted;

    public VerifyEmailViewModel(@NonNull Application application) {
        super(application);
    }

    LiveData<String> email() {
        return email;
    }

    LiveData<Long> resendAt() {
        return resendAt;
    }

    LiveData<VerifyEmailState> state() {
        return state;
    }

    /**
     * Gọi một lần khi mở màn hình. Không phải ngay sau đăng ký thì hỏi lại máy chủ (GetMe) xem email đã được xác
     * thực ở máy khác chưa; nếu máy này chưa từng gửi mã cho tài khoản thì tự gửi một lần.
     */
    void start(boolean afterRegister) {
        if (isStarted) {
            return;
        }
        isStarted = true;
        AuthService auth = services.authService();
        services.executors().dbRead().execute(() -> {
            Result<User> user = auth.currentUser();
            email.postValue(user.isOk() ? user.value.email() : "");
            resendAt.postValue(auth.resendCountdown().availableAtMillis());
        });
        if (afterRegister) {
            return;
        }
        state.setValue(VerifyEmailState.BUSY);
        services.executors().io().execute(() -> {
            Result<Boolean> refreshed = auth.refreshAccount();
            if (refreshed.isOk() && !refreshed.value) {
                finishVerified();
                return;
            }
            if (refreshed.error == ErrorCode.UNAUTHENTICATED || refreshed.error == ErrorCode.ACCOUNT_DELETED) {
                // Máy chủ đã kết thúc phiên: màn hình đưa về đăng nhập.
                state.postValue(VerifyEmailState.failed(refreshed.error));
                return;
            }
            if (auth.needsEmailVerification() && auth.resendCountdown().availableAtMillis() == 0) {
                postSendResult(auth.sendVerificationEmail());
            } else {
                // Không đọc được GetMe (mất mạng…) thì vẫn cho nhập mã, không báo lỗi.
                state.postValue(VerifyEmailState.IDLE);
            }
        });
    }

    void verify(String code) {
        if (isBusy()) {
            return;
        }
        state.setValue(VerifyEmailState.BUSY);
        services.executors().io().execute(() -> {
            Result<Void> result = services.authService().verifyEmail(code);
            if (result.isOk()) {
                finishVerified();
            } else {
                state.postValue(VerifyEmailState.failed(result.error));
            }
        });
    }

    void resend() {
        if (isBusy()) {
            return;
        }
        state.setValue(VerifyEmailState.BUSY);
        services.executors().io().execute(() -> postSendResult(services.authService().sendVerificationEmail()));
    }

    void logout() {
        if (isBusy()) {
            return;
        }
        state.setValue(VerifyEmailState.BUSY);
        services.executors().io().execute(() -> {
            Result<Void> result = services.authService().logout();
            state.postValue(result.isOk() ? VerifyEmailState.LOGGED_OUT : VerifyEmailState.failed(result.error));
        });
    }

    /**
     * Có mạng trở lại thì bỏ cảnh báo mất mạng.
     */
    void onNetworkChanged(boolean isOnline) {
        VerifyEmailState current = state.getValue();
        if (isOnline && current != null && current.error() == ErrorCode.NETWORK_OFFLINE) {
            state.setValue(VerifyEmailState.IDLE);
        }
    }

    private boolean isBusy() {
        VerifyEmailState current = state.getValue();
        return current != null && current.isBusy();
    }

    private void postSendResult(Result<VerificationEmail> result) {
        resendAt.postValue(services.authService().resendCountdown().availableAtMillis());
        if (result.isOk() && result.value.alreadyVerified()) {
            finishVerified();
        } else if (result.isOk()) {
            state.postValue(VerifyEmailState.SENT);
        } else if (result.error == ErrorCode.RATE_LIMITED) {
            // Đồng hồ đếm ngược trên nút đã nói phải chờ bao lâu.
            state.postValue(VerifyEmailState.IDLE);
        } else {
            state.postValue(VerifyEmailState.failed(result.error));
        }
    }

    private void finishVerified() {
        // Email đã xác thực: kéo dữ liệu về như sau khi đăng nhập.
        services.syncScheduler().onSignedIn();
        state.postValue(VerifyEmailState.DONE);
    }
}
