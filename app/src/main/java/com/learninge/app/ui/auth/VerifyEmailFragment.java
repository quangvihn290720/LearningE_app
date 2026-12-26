package com.learninge.app.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.learninge.app.R;
import com.learninge.app.core.ErrorCode;
import com.learninge.app.databinding.FragmentVerifyEmailBinding;
import com.learninge.app.domain.rules.ResendCountdown;
import com.learninge.app.reminder.ReminderScheduler;
import com.learninge.app.ui.common.BaseFragment;
import com.learninge.app.ui.common.ErrorMessages;
import com.learninge.app.ui.common.FeedbackBannerView;
import com.learninge.app.ui.main.MainActivity;

/**
 * Xác thực email: nhập mã 6 chữ số, gửi lại mã sau khi hết đếm ngược, hoặc đăng xuất.
 */
public class VerifyEmailFragment extends BaseFragment {
    private FragmentVerifyEmailBinding binding;
    private VerifyEmailViewModel viewModel;
    private CountDownTimer resendTimer;
    private boolean hasLeft;

    public VerifyEmailFragment() {
        super(R.layout.fragment_verify_email);
    }

    @Override
    protected boolean hasDarkHeader() {
        return true;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentVerifyEmailBinding.bind(view);
        padStatusBar(binding.headerVerify);
        Bundle arguments = getArguments();
        boolean afterRegister = VerifyEmailFragmentArgs.fromBundle(arguments != null ? arguments : new Bundle())
                .getAfterRegister();
        viewModel = new ViewModelProvider(this).get(VerifyEmailViewModel.class);

        viewModel.email().observe(getViewLifecycleOwner(), email ->
                binding.tvVerifyMessage.setText(getString(R.string.verify_email_message, email)));
        viewModel.resendAt().observe(getViewLifecycleOwner(), this::startResendTimer);
        viewModel.state().observe(getViewLifecycleOwner(), state -> render(state, afterRegister));
        services().networkMonitor().online().observe(getViewLifecycleOwner(), viewModel::onNetworkChanged);

        binding.btnVerify.setOnClickListener(v -> submit());
        binding.etCode.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE && binding.btnVerify.isEnabled()) {
                submit();
            }
            return false;
        });
        binding.btnResend.setOnClickListener(v -> viewModel.resend());
        binding.btnVerifyLogout.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.me_logout_title)
                .setMessage(R.string.verify_email_logout_message)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.me_logout_confirm, (dialog, which) -> viewModel.logout())
                .show());

        viewModel.start(afterRegister);
    }

    @Override
    public void onDestroyView() {
        stopResendTimer();
        binding = null;
        super.onDestroyView();
    }

    private void submit() {
        binding.tilCode.setError(null);
        CharSequence code = binding.etCode.getText();
        viewModel.verify(code == null ? "" : code.toString());
    }

    private void render(VerifyEmailState state, boolean afterRegister) {
        if (state.isDone()) {
            leave(afterRegister);
            return;
        }
        ErrorCode error = state.error();
        if (state.isLoggedOut() || error == ErrorCode.UNAUTHENTICATED || error == ErrorCode.ACCOUNT_DELETED) {
            // Phiên đã hết (tự đăng xuất hoặc máy chủ kết thúc): về màn đăng nhập.
            openLogin(error);
            return;
        }
        binding.btnVerify.setEnabled(!state.isBusy());
        binding.btnVerify.setText(state.isBusy() ? R.string.common_sending : R.string.verify_email_submit);
        binding.tilCode.setEnabled(!state.isBusy());
        binding.btnVerifyLogout.setEnabled(!state.isBusy());
        renderResend(state.isBusy());

        binding.tilCode.setError(state.isCodeError() ? getString(error == ErrorCode.VALIDATION
                ? R.string.verify_email_code_format : R.string.error_invalid_verification_code) : null);
        if (state.isSent()) {
            binding.bannerVerify.show(FeedbackBannerView.Kind.SUCCESS, getString(R.string.verify_email_sent));
        } else if (error == null || state.isCodeError()) {
            binding.bannerVerify.hide();
        } else if (error == ErrorCode.NETWORK_OFFLINE) {
            binding.bannerVerify.show(FeedbackBannerView.Kind.WARNING, getString(R.string.auth_offline));
        } else {
            binding.bannerVerify.show(FeedbackBannerView.Kind.ERROR, ErrorMessages.of(requireContext(), error));
        }
        if (error == ErrorCode.VERIFICATION_CODE_EXPIRED || error == ErrorCode.INVALID_VERIFICATION_CODE) {
            binding.etCode.selectAll();
        }
    }

    // Đang gửi thì khóa nút; còn đếm ngược thì nút hiện số giây.
    private void renderResend(boolean isBusy) {
        long left = currentCountdown().secondsLeft(services().clock());
        binding.btnResend.setEnabled(!isBusy && left == 0);
        binding.btnResend.setText(left == 0 ? getString(R.string.verify_email_resend)
                : getString(R.string.verify_email_resend_wait, (int) left));
    }

    private ResendCountdown currentCountdown() {
        Long at = viewModel.resendAt().getValue();
        return new ResendCountdown(at == null ? 0 : at);
    }

    private boolean isBusy() {
        VerifyEmailState state = viewModel.state().getValue();
        return state != null && state.isBusy();
    }

    private void startResendTimer(Long availableAt) {
        stopResendTimer();
        renderResend(isBusy());
        long left = new ResendCountdown(availableAt == null ? 0 : availableAt).secondsLeft(services().clock());
        if (left == 0) {
            return;
        }
        resendTimer = new CountDownTimer(left * 1_000, 1_000) {
            @Override
            public void onTick(long millisLeft) {
                if (binding != null) {
                    renderResend(isBusy());
                }
            }

            @Override
            public void onFinish() {
                if (binding != null) {
                    renderResend(isBusy());
                }
            }
        }.start();
    }

    private void stopResendTimer() {
        if (resendTimer != null) {
            resendTimer.cancel();
            resendTimer = null;
        }
    }

    private void leave(boolean afterRegister) {
        if (hasLeft) {
            return;
        }
        hasLeft = true;
        if (afterRegister) {
            // Vừa đăng ký: thiết lập lần đầu như trước khi có bước xác thực.
            NavHostFragment.findNavController(this)
                    .navigate(VerifyEmailFragmentDirections.actionVerifyEmailToSetup());
        } else {
            startActivity(new Intent(requireContext(), MainActivity.class));
            requireActivity().finish();
        }
    }

    private void openLogin(@Nullable ErrorCode reason) {
        if (hasLeft) {
            return;
        }
        hasLeft = true;
        // Báo hết phiên (nếu có) đã được xử lý ở đây, MainActivity sau này không báo lại.
        services().sessionEvents().consume();
        ReminderScheduler.disable(requireContext());
        startActivity(reason == null ? AuthActivity.newLoginTask(requireContext())
                : AuthActivity.newTask(requireContext(), reason));
        requireActivity().finish();
    }
}
