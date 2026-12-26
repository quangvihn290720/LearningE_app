package com.learninge.app.ui.auth;

import android.content.Intent;
import android.os.CountDownTimer;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;
import com.learninge.app.NavAuthDirections;
import com.learninge.app.R;
import com.learninge.app.core.ErrorCode;
import com.learninge.app.ui.common.BaseFragment;
import com.learninge.app.ui.common.ErrorMessages;
import com.learninge.app.ui.common.FeedbackBannerView;
import com.learninge.app.ui.common.GoogleSignIn;
import com.learninge.app.ui.main.MainActivity;

/**
 * Phần chung của màn Đăng nhập và màn Đăng ký: nút gửi, thẻ lỗi, đếm ngược khóa tạm, vào app chính.
 */
abstract class AuthFormFragment extends BaseFragment {
    private final GoogleSignIn google = new GoogleSignIn();
    private CountDownTimer lockTimer;

    AuthFormFragment(@LayoutRes int layout) {
        super(layout);
    }

    @Override
    public void onDestroyView() {
        stopLockTimer();
        google.cancel();
        super.onDestroyView();
    }

    /**
     * Nút "Đăng nhập với Google": ẩn khi bản build chưa có Web client ID của máy chủ.
     */
    void setUpGoogleButton(MaterialButton button, View divider, AuthFormViewModel viewModel) {
        boolean isShown = GoogleSignIn.isConfigured();
        button.setVisibility(isShown ? View.VISIBLE : View.GONE);
        divider.setVisibility(isShown ? View.VISIBLE : View.GONE);
        button.setOnClickListener(v -> {
            if (viewModel.isLoading()) {
                return;
            }
            google.request(requireActivity(), new GoogleSignIn.Callback() {
                @Override
                public void onSuccess(@NonNull String idToken, @NonNull String email) {
                    viewModel.signInWithGoogle(idToken, email);
                }

                @Override
                public void onCancelled() {
                    // Người dùng tự đóng bảng chọn: không báo gì.
                }

                @Override
                public void onError(int message) {
                    if (getView() != null) {
                        Snackbar.make(getView(), message, Snackbar.LENGTH_LONG).show();
                    }
                }
            });
        });
    }

    /**
     * Đã đăng nhập nhưng email chưa xác thực: sang màn nhập mã, bỏ màn đăng nhập/đăng ký khỏi ngăn xếp.
     */
    void openVerifyEmail(boolean afterRegister) {
        NavHostFragment.findNavController(this)
                .navigate(NavAuthDirections.actionGlobalVerifyEmail().setAfterRegister(afterRegister));
    }

    static String text(TextInputLayout field) {
        TextView input = field.getEditText();
        return input == null ? "" : input.getText().toString();
    }

    /**
     * Gọi lại với mọi trường mỗi lần trạng thái đổi: hết lỗi thì xóa chữ lỗi.
     */
    void showFieldError(TextInputLayout field, boolean hasError, @StringRes int message) {
        field.setError(hasError ? getString(message) : null);
    }

    /**
     * Màn hình có điều kiện riêng để bấm gửi (vd Đăng ký chờ token Turnstile). Mặc định luôn được.
     */
    boolean canSubmit() {
        return true;
    }

    void renderForm(AuthFormState state, MaterialButton submit, @StringRes int label, FeedbackBannerView banner) {
        stopLockTimer();
        submit.setEnabled(!state.isLoading() && canSubmit());
        boolean canRetry = isNetworkError(state.error());
        submit.setText(state.isLoading() ? R.string.common_sending : canRetry ? R.string.common_retry : label);
        submit.setIconResource(canRetry ? R.drawable.ic_refresh : 0);
        renderBanner(state, banner);
        if (state.isDone() && state.needsVerification()) {
            openVerifyEmail(false);
        } else if (state.isDone()) {
            startActivity(new Intent(requireContext(), MainActivity.class));
            requireActivity().finish();
        } else if (state.lockedUntil() > SystemClock.elapsedRealtime()) {
            startLockTimer(state.lockedUntil(), submit, label);
        }
    }

    void renderBanner(AuthFormState state, FeedbackBannerView banner) {
        boolean isShownAtField = state.error() == ErrorCode.EMAIL_TAKEN || state.error() == ErrorCode.NICKNAME_TAKEN;
        if (state.error() == null || isShownAtField) {
            banner.hide();
        } else if (state.error() == ErrorCode.NETWORK_OFFLINE) {
            banner.show(FeedbackBannerView.Kind.WARNING, getString(R.string.auth_offline));
        } else {
            banner.show(FeedbackBannerView.Kind.ERROR, ErrorMessages.of(requireContext(), state.error()));
        }
    }

    /**
     * Khóa mọi trường khi đang gửi.
     */
    static void setFieldsEnabled(boolean isEnabled, TextInputLayout... fields) {
        for (TextInputLayout field : fields) {
            field.setEnabled(isEnabled);
        }
    }

    private static boolean isNetworkError(ErrorCode error) {
        return error == ErrorCode.NETWORK_OFFLINE || error == ErrorCode.NETWORK_TIMEOUT
                || error == ErrorCode.SERVER_UNAVAILABLE;
    }

    private void startLockTimer(long until, MaterialButton submit, @StringRes int label) {
        submit.setEnabled(false);
        lockTimer = new CountDownTimer(until - SystemClock.elapsedRealtime(), 1_000) {
            @Override
            public void onTick(long millisLeft) {
                submit.setText(getString(R.string.login_locked, (millisLeft + 999) / 1_000));
            }

            @Override
            public void onFinish() {
                submit.setEnabled(canSubmit());
                submit.setText(label);
            }
        }.start();
    }

    private void stopLockTimer() {
        if (lockTimer != null) {
            lockTimer.cancel();
            lockTimer = null;
        }
    }
}
