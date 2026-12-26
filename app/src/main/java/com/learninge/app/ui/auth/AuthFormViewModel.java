package com.learninge.app.ui.auth;

import android.app.Application;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.data.model.User;
import com.learninge.app.domain.rules.RegisterForm;
import com.learninge.app.ui.common.BaseViewModel;

import java.util.function.Supplier;

/**
 * Gửi form đăng nhập/đăng ký trên luồng {@code io}; chặn bấm đúp khi đang gửi.
 */
public class AuthFormViewModel extends BaseViewModel {
    private final MutableLiveData<String> lastEmail = new MutableLiveData<>();
    private final MutableLiveData<Integer> switchWarning = new MutableLiveData<>();
    private final MutableLiveData<AuthFormState> state = new MutableLiveData<>(AuthFormState.IDLE);
    /** Token Cloudflare Turnstile đang có ở màn Đăng ký; null = chưa có hoặc đã dùng. */
    private final MutableLiveData<String> turnstileToken = new MutableLiveData<>();
    /** Lần đăng nhập đang chờ người dùng đồng ý mất thay đổi chưa đồng bộ; null = không chờ. */
    private Supplier<Result<User>> pendingSwitch;

    public AuthFormViewModel(@NonNull Application application) {
        super(application);
    }

    LiveData<AuthFormState> state() {
        return state;
    }

    LiveData<String> lastEmail() {
        return lastEmail;
    }

    /**
     * Số thay đổi sẽ mất nếu đăng nhập tài khoản khác; null khi không cần hỏi.
     */
    LiveData<Integer> switchWarning() {
        return switchWarning;
    }

    void loadLastEmail() {
        services.executors().dbRead().execute(() -> lastEmail.postValue(services.authService().lastEmail()));
    }

    /**
     * Đăng nhập, hỏi trước nếu máy còn thay đổi chưa đồng bộ của tài khoản khác.
     */
    void login(String email, String password) {
        guardSwitch(email, () -> services.authService().login(email, password));
    }

    /**
     * Đăng nhập với Google bằng ID token đã lấy. {@code email} là email Google người dùng chọn, dùng để hỏi
     * như đăng nhập thường.
     */
    void signInWithGoogle(String idToken, String email) {
        guardSwitch(email, () -> services.authService().signInWithGoogle(idToken));
    }

    /** Người dùng chọn "Vẫn đăng nhập" ở hộp thoại đổi tài khoản. */
    void continueSwitch() {
        Supplier<Result<User>> request = pendingSwitch;
        pendingSwitch = null;
        switchWarning.setValue(null);
        if (request != null) {
            submit(request);
        }
    }

    /** Đang gửi thì không mở thêm bảng chọn Google. */
    boolean isLoading() {
        return state.getValue() != null && state.getValue().isLoading();
    }

    void cancelSwitch() {
        pendingSwitch = null;
        switchWarning.setValue(null);
    }

    private void guardSwitch(String email, Supplier<Result<User>> request) {
        services.executors().dbRead().execute(() -> {
            int lost = services.authService().pendingLostBySwitchingTo(email);
            services.executors().main().execute(() -> {
                pendingSwitch = request;
                if (lost > 0) {
                    switchWarning.setValue(lost);
                } else {
                    continueSwitch();
                }
            });
        });
    }

    /**
     * Có mạng trở lại thì bỏ cảnh báo mất mạng, giữ nguyên dữ liệu đã nhập.
     */
    void onNetworkChanged(boolean isOnline) {
        AuthFormState current = state.getValue();
        if (isOnline && current != null && current.error() == ErrorCode.NETWORK_OFFLINE) {
            state.setValue(AuthFormState.IDLE);
        }
    }

    LiveData<String> turnstileToken() {
        return turnstileToken;
    }

    /** Widget cấp token mới, hoặc {@code null} khi token cũ hết hiệu lực. */
    void setTurnstileToken(String token) {
        turnstileToken.setValue(token);
    }

    /**
     * {@code isTurnstileEnabled}: bản build bật Turnstile, khi đó gửi kèm token hiện có.
     */
    void register(RegisterForm form, boolean isTurnstileEnabled) {
        if (isLoading()) {
            return;
        }
        String token = TurnstileRules.tokenToSend(isTurnstileEnabled, turnstileToken.getValue());
        submit(() -> services.authService().register(form, token));
        // Token chỉ dùng được một lần: gửi đi là bỏ, lỗi thì màn hình reset widget để lấy token mới. Bỏ sau
        // submit để màn hình đã thấy trạng thái đang gửi.
        turnstileToken.setValue(null);
    }

    private void submit(Supplier<Result<User>> request) {
        if (state.getValue() != null && state.getValue().isLoading()) {
            return;
        }
        state.setValue(AuthFormState.LOADING);
        services.executors().io().execute(() -> {
            Result<User> result = request.get();
            if (result.isOk()) {
                // Máy thứ hai kéo dữ liệu về ngay (bỏ qua khi email chưa xác thực).
                services.syncScheduler().onSignedIn();
            }
            state.postValue(result.isOk() ? AuthFormState.done(services.authService().needsEmailVerification())
                    : AuthFormState.failed(result, SystemClock.elapsedRealtime()));
        });
    }
}
