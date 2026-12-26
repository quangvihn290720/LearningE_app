package com.learninge.app.ui.auth;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.learninge.app.BuildConfig;
import com.learninge.app.R;
import com.learninge.app.core.ErrorCode;
import com.learninge.app.databinding.FragmentRegisterBinding;
import com.learninge.app.domain.rules.AccountRules.Field;
import com.learninge.app.domain.rules.RegisterForm;

import java.util.Arrays;
import java.util.Set;

/**
 * Đăng ký. Bản build có site key và tên miền Turnstile thì hiện widget Cloudflare Turnstile, nút Đăng ký chỉ bấm
 * được khi đã có token.
 */
public class RegisterFragment extends AuthFormFragment {
    private final boolean isTurnstileEnabled =
            TurnstileRules.isEnabled(BuildConfig.TURNSTILE_SITE_KEY, BuildConfig.TURNSTILE_HOST);
    private AuthFormViewModel viewModel;
    private TurnstileView turnstile;
    private boolean isTurnstileFailed;
    /** Đã gửi Register kèm token, chờ kết quả: lỗi thì reset widget. Đăng nhập Google không dùng token. */
    private boolean isRegisterSent;

    public RegisterFragment() {
        super(R.layout.fragment_register);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        FragmentRegisterBinding binding = FragmentRegisterBinding.bind(view);
        padStatusBar(binding.headerRegister);
        String[] questions = getResources().getStringArray(R.array.security_questions);
        binding.actQuestion.setAdapter(new ArrayAdapter<>(requireContext(),
                com.google.android.material.R.layout.m3_auto_complete_simple_item, questions));
        viewModel = new ViewModelProvider(this).get(AuthFormViewModel.class);
        isRegisterSent = false;
        viewModel.state().observe(getViewLifecycleOwner(), state -> render(binding, state));
        services().networkMonitor().online().observe(getViewLifecycleOwner(), viewModel::onNetworkChanged);
        binding.toolbarRegister.setNavigationOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        binding.btnRegister.setOnClickListener(v -> {
            isRegisterSent = isTurnstileEnabled;
            viewModel.register(form(binding, questions), isTurnstileEnabled);
        });
        setUpGoogleButton(binding.btnGoogle, binding.llGoogleDivider, viewModel);
        viewModel.switchWarning().observe(getViewLifecycleOwner(), lost -> confirmSwitch(viewModel, lost));
        setUpTurnstile(binding);
    }

    @Override
    public void onDestroyView() {
        if (turnstile != null) {
            turnstile.destroy();
            turnstile = null;
        }
        super.onDestroyView();
    }

    @Override
    boolean canSubmit() {
        return viewModel == null || TurnstileRules.canSubmit(isTurnstileEnabled, viewModel.turnstileToken().getValue());
    }

    private void setUpTurnstile(FragmentRegisterBinding binding) {
        binding.llTurnstile.setVisibility(isTurnstileEnabled ? View.VISIBLE : View.GONE);
        if (!isTurnstileEnabled) {
            return;
        }
        // View mới thì widget mới: bỏ token của view cũ (xoay màn hình), chờ token mới.
        viewModel.setTurnstileToken(null);
        isTurnstileFailed = false;
        turnstile = binding.turnstileRegister;
        viewModel.turnstileToken().observe(getViewLifecycleOwner(), token -> {
            renderTurnstile(binding, token);
            AuthFormState state = viewModel.state().getValue();
            if (state != null && !state.isDone()) {
                render(binding, state);
            }
        });
        binding.btnTurnstileRetry.setOnClickListener(v -> turnstile.reset());
        // Có mạng lại mà widget đang báo lỗi thì thử lại luôn.
        services().networkMonitor().online().observe(getViewLifecycleOwner(), isOnline -> {
            if (Boolean.TRUE.equals(isOnline) && turnstile != null) {
                turnstile.retryIfFailed();
            }
        });
        turnstile.start(BuildConfig.TURNSTILE_SITE_KEY, BuildConfig.TURNSTILE_HOST, new TurnstileView.Listener() {
            @Override
            public void onToken(@NonNull String token) {
                isTurnstileFailed = false;
                viewModel.setTurnstileToken(token);
            }

            @Override
            public void onCleared(boolean isFailed) {
                isTurnstileFailed = isFailed;
                // setValue luôn báo lại kể cả khi token vốn đã null, dòng trạng thái được cập nhật theo.
                viewModel.setTurnstileToken(null);
            }
        });
    }

    private void renderTurnstile(FragmentRegisterBinding binding, String token) {
        boolean hasToken = TurnstileRules.isToken(token);
        binding.tvTurnstileStatus.setText(hasToken ? R.string.turnstile_done
                : isTurnstileFailed ? R.string.turnstile_failed : R.string.turnstile_waiting);
        binding.btnTurnstileRetry.setVisibility(!hasToken && isTurnstileFailed ? View.VISIBLE : View.GONE);
    }

    // Đăng nhập Google từ màn Đăng ký cũng hỏi trước khi mất thay đổi chưa đồng bộ của tài khoản khác.
    private void confirmSwitch(AuthFormViewModel viewModel, Integer lost) {
        if (lost == null) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.login_switch_title)
                .setMessage(getResources().getQuantityString(R.plurals.login_switch_message, lost, lost))
                .setNegativeButton(R.string.login_switch_stay, (dialog, which) -> viewModel.cancelSwitch())
                .setPositiveButton(R.string.login_switch_continue, (dialog, which) -> viewModel.continueSwitch())
                .setCancelable(false)
                .show();
    }

    private static RegisterForm form(FragmentRegisterBinding binding, String[] questions) {
        // indexOf trả -1 khi chưa chọn, +1 thành 0 = chưa chọn (câu hỏi 1..5).
        int questionId = Arrays.asList(questions).indexOf(text(binding.tilQuestion)) + 1;
        return new RegisterForm(text(binding.tilEmail), text(binding.tilNickname), text(binding.tilDisplayName),
                text(binding.tilPassword), text(binding.tilConfirm), questionId, text(binding.tilAnswer));
    }

    private void render(FragmentRegisterBinding binding, AuthFormState state) {
        if (state.isDone() && state.needsVerification()) {
            // Máy chủ đã gửi mã khi đăng ký: nhập mã trước, xong mới tới màn Thiết lập.
            openVerifyEmail(true);
            return;
        }
        if (state.isDone()) {
            // Sau đăng ký (kể cả bằng Google) → màn Thiết lập lần đầu, không vào MainActivity trực tiếp
            NavHostFragment.findNavController(this)
                    .navigate(RegisterFragmentDirections.actionRegisterToSetup());
            return;
        }
        if (isRegisterSent && !state.isLoading() && turnstile != null) {
            // Hạ cờ trước khi reset: reset xóa token, LiveData báo lại và gọi render lồng vào đây.
            isRegisterSent = false;
            // Đã gửi token mà đăng ký không thành công (lỗi gì cũng vậy): token đã dùng, lấy token mới.
            turnstile.reset();
        }
        renderForm(state, binding.btnRegister, R.string.register_submit, binding.bannerRegister);
        binding.btnGoogle.setEnabled(!state.isLoading());
        binding.btnTurnstileRetry.setEnabled(!state.isLoading());
        setFieldsEnabled(!state.isLoading(), binding.tilDisplayName, binding.tilEmail, binding.tilNickname,
                binding.tilPassword, binding.tilConfirm, binding.tilQuestion, binding.tilAnswer);
        Set<Field> errors = state.fieldErrors();
        showFieldError(binding.tilEmail, errors.contains(Field.EMAIL), state.error() == ErrorCode.EMAIL_TAKEN
                ? R.string.register_error_email_taken : R.string.register_error_email);
        showFieldError(binding.tilNickname, errors.contains(Field.NICKNAME), state.error() == ErrorCode.NICKNAME_TAKEN
                ? R.string.register_error_nickname_taken : R.string.register_error_nickname);
        showFieldError(binding.tilDisplayName, errors.contains(Field.DISPLAY_NAME),
                R.string.register_error_display_name);
        showFieldError(binding.tilPassword, errors.contains(Field.PASSWORD), R.string.register_error_password);
        showFieldError(binding.tilConfirm, errors.contains(Field.CONFIRM), R.string.register_error_confirm);
        showFieldError(binding.tilQuestion, errors.contains(Field.QUESTION), R.string.register_error_question);
        showFieldError(binding.tilAnswer, errors.contains(Field.ANSWER), R.string.register_error_answer);
    }
}
