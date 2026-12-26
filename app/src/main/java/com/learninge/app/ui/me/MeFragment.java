package com.learninge.app.ui.me;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.learninge.app.NavMainDirections;
import com.learninge.app.R;
import com.learninge.app.core.ErrorCode;
import com.learninge.app.data.model.Settings;
import com.learninge.app.data.model.User;
import com.learninge.app.data.repo.AccountRepository;
import com.learninge.app.databinding.FragmentMeBinding;
import com.learninge.app.domain.rules.AccountRules;
import com.learninge.app.reminder.ReminderScheduler;
import com.learninge.app.ui.auth.AuthActivity;
import com.learninge.app.ui.common.BaseFragment;
import com.learninge.app.ui.common.ErrorMessages;
import com.learninge.app.ui.common.GoogleSignIn;

import java.util.Locale;

/**
 * Tôi: hồ sơ, cài đặt học và thao tác tài khoản.
 */
public class MeFragment extends BaseFragment {

    private static final String TIME_PICKER_TAG = "me_time_picker";

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    this::onNotificationPermissionResult);

    private MeViewModel viewModel;
    private FragmentMeBinding binding;
    private String level = "A1";
    private int dailyGoal = 10;
    private boolean reminderEnabled;
    private int reminderHour = 20;
    private int reminderMinute;
    private boolean settingsLoaded;
    private boolean renderingReminder;
    private boolean awaitingNotificationPermission;

    private AlertDialog profileDialog;
    private TextInputLayout tilNickname;
    private TextInputLayout tilDisplayName;

    private AlertDialog deleteDialog;
    private TextInputLayout tilPassword;
    private final GoogleSignIn google = new GoogleSignIn();

    private AlertDialog logoutDialog;

    public MeFragment() {
        super(R.layout.fragment_me);
    }

    @Override
    protected boolean hasDarkHeader() {
        return true;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentMeBinding.bind(view);
        padStatusBar(binding.headerMe);

        viewModel = new ViewModelProvider(this).get(MeViewModel.class);

        boolean signedIn = services().sessionStore().isSignedIn();
        binding.cardMeGuest.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        binding.cardMeProfile.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.cardMeSettings.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        // Tài khoản chỉ có Google không có mật khẩu để đổi (máy chủ từ chối).
        boolean hasPassword = services().sessionStore().hasPassword();
        binding.rowChangePassword.setVisibility(signedIn && hasPassword ? View.VISIBLE : View.GONE);
        binding.rowSessions.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.rowLogout.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        binding.rowDeleteAccount.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        setSettingsEnabled(false);

        binding.btnMeLogin.setOnClickListener(v ->
                startActivity(AuthActivity.newLoginTask(requireContext())));

        binding.rowProgress.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalProgress()));
        binding.rowSync.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalSync()));
        binding.rowSessions.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalSessions()));
        binding.rowLeaderboard.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalLeaderboard()));
        binding.rowChangePassword.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalChangePassword()));
        binding.rowAbout.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(NavMainDirections.actionGlobalAbout()));

        binding.btnMeEdit.setOnClickListener(v -> showProfileDialog());
        binding.chipMeLevelA1.setOnClickListener(v -> changeLevel("A1"));
        binding.chipMeLevelA2.setOnClickListener(v -> changeLevel("A2"));
        binding.chipMeLevelB1.setOnClickListener(v -> changeLevel("B1"));
        binding.chipMeGoal5.setOnClickListener(v -> changeGoal(5));
        binding.chipMeGoal10.setOnClickListener(v -> changeGoal(10));
        binding.chipMeGoal15.setOnClickListener(v -> changeGoal(15));
        binding.chipMeGoal20.setOnClickListener(v -> changeGoal(20));
        binding.switchMeReminder.setOnCheckedChangeListener((button, checked) -> {
            if (renderingReminder || !settingsLoaded) {
                return;
            }
            if (checked) {
                requestReminderOn();
            } else {
                applyReminder(false);
            }
        });
        binding.rowMeReminderTime.setOnClickListener(v -> {
            if (settingsLoaded && reminderEnabled) {
                showTimePicker();
            }
        });

        binding.rowLogout.setOnClickListener(v -> viewModel.requestLogout());
        binding.rowDeleteAccount.setOnClickListener(v -> showDeleteDialog());

        viewModel.user().observe(getViewLifecycleOwner(), user -> {
            if (user == null) {
                return;
            }
            boolean isAccount = !AccountRepository.GUEST_EMAIL.equals(user.email())
                    && !AccountRepository.GUEST_UUID.equals(user.serverUuid());
            binding.cardMeProfile.setVisibility(isAccount ? View.VISIBLE : View.GONE);
            binding.cardMeSettings.setVisibility(isAccount ? View.VISIBLE : View.GONE);
            renderUser(user);
        });
        viewModel.settings().observe(getViewLifecycleOwner(), this::renderSettings);
        viewModel.settingsError().observe(getViewLifecycleOwner(), ignored -> {
            ErrorCode error = viewModel.consumeSettingsError();
            if (error != null) {
                Snackbar.make(binding.getRoot(), ErrorMessages.of(requireContext(), error),
                        Snackbar.LENGTH_LONG).show();
            }
        });

        viewModel.profileResult().observe(getViewLifecycleOwner(), result -> {
            if (result == null || !viewModel.consumeProfile()) {
                return;
            }
            if (result.isOk()) {
                closeProfileDialog();
                Snackbar.make(binding.getRoot(), R.string.me_profile_saved, Snackbar.LENGTH_SHORT).show();
            } else if (result.error == ErrorCode.NICKNAME_TAKEN
                    && profileDialog != null && tilNickname != null) {
                tilNickname.setError(getString(R.string.me_profile_nickname_taken));
                setProfileSaving(false);
            } else if (result.error == ErrorCode.VALIDATION
                    && profileDialog != null && tilNickname != null && tilDisplayName != null) {
                showProfileErrors(result.detail);
                setProfileSaving(false);
            } else if (result.error == ErrorCode.NETWORK_OFFLINE && profileDialog != null) {
                Snackbar.make(binding.getRoot(), R.string.me_profile_offline,
                        Snackbar.LENGTH_LONG).show();
                setProfileSaving(false);
            } else {
                // Lỗi phía server (UNAVAILABLE/INTERNAL/…): giữ dialog để người dùng không mất nội dung đã nhập.
                setProfileSaving(false);
                Snackbar.make(binding.getRoot(), ErrorMessages.of(requireContext(), result.error),
                        Snackbar.LENGTH_LONG).show();
            }
        });

        viewModel.logoutPrompt().observe(getViewLifecycleOwner(), ignored -> {
            Integer value = viewModel.consumeLogoutPrompt();
            if (value == null) {
                return;
            }
            if (value == MeViewModel.PROMPT_CONFIRM) {
                showLogoutConfirm();
            } else if (value == MeViewModel.PROMPT_UNKNOWN) {
                showLogoutPendingUnknown();
            } else {
                showLogoutPending(value);
            }
        });

        viewModel.logoutResult().observe(getViewLifecycleOwner(), result -> {
            if (result == null || !viewModel.consumeLogout()) {
                return;
            }
            setLogoutButtonsEnabled(true);
            if (result.isOk()) {
                openLogin();
                return;
            }
            // Giữ phiên khi xoá dữ liệu cục bộ lỗi để người dùng còn có thể thử lại.
            Snackbar.make(binding.getRoot(), ErrorMessages.of(requireContext(), result.error),
                    Snackbar.LENGTH_LONG).show();
        });

        viewModel.deleteResult().observe(getViewLifecycleOwner(), result -> {
            if (result == null || !viewModel.consumeDelete()) {
                return;
            }
            if (result.isOk()) {
                closeDeleteDialog();
                openLogin();
                return;
            }
            if (deleteDialog != null) {
                deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            }
            boolean isGoogleOnly = !services().sessionStore().hasPassword();
            if (result.error == ErrorCode.GOOGLE_TOKEN_INVALID
                    || (isGoogleOnly && result.error == ErrorCode.INVALID_CREDENTIALS)) {
                // Xác nhận bằng Google không được chấp nhận: chọn lại tài khoản Google.
                Snackbar.make(binding.getRoot(), R.string.error_google_token_invalid,
                        Snackbar.LENGTH_LONG).show();
                return;
            }
            if (result.error == ErrorCode.INVALID_CREDENTIALS) {
                if (tilPassword != null) {
                    tilPassword.setError(getString(R.string.me_delete_wrong_password));
                } else {
                    Snackbar.make(binding.getRoot(), R.string.me_delete_wrong_password,
                            Snackbar.LENGTH_LONG).show();
                }
                return;
            }
            String message = result.error == ErrorCode.NETWORK_OFFLINE
                    ? getString(R.string.me_delete_offline)
                    : ErrorMessages.of(requireContext(), result.error);
            Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
        });

        viewModel.load();
    }

    @Override
    public void onDestroyView() {
        google.cancel();
        if (profileDialog != null) {
            profileDialog.dismiss();
        }
        if (deleteDialog != null) {
            deleteDialog.dismiss();
        }
        if (logoutDialog != null) {
            logoutDialog.dismiss();
        }
        binding = null;
        super.onDestroyView();
    }

    private void changeLevel(String value) {
        if (!settingsLoaded) {
            return;
        }
        if (!value.equals(level)) {
            level = value;
            viewModel.updatePreferences(level, dailyGoal, reminderEnabled, reminderHour, reminderMinute);
        }
        renderLevel();
    }

    private void changeGoal(int value) {
        if (!settingsLoaded) {
            return;
        }
        if (value != dailyGoal) {
            dailyGoal = value;
            viewModel.updatePreferences(level, dailyGoal, reminderEnabled, reminderHour, reminderMinute);
        }
        renderGoal();
    }

    private void requestReminderOn() {
        if (hasNotificationPermission()) {
            applyReminder(true);
            return;
        }
        renderingReminder = true;
        binding.switchMeReminder.setChecked(false);
        renderingReminder = false;
        awaitingNotificationPermission = true;
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    private void onNotificationPermissionResult(boolean granted) {
        if (!awaitingNotificationPermission) {
            return;
        }
        awaitingNotificationPermission = false;
        if (binding == null || !isAdded()) {
            return;
        }
        if (granted) {
            renderingReminder = true;
            binding.switchMeReminder.setChecked(true);
            renderingReminder = false;
            applyReminder(true);
        } else {
            Snackbar.make(binding.getRoot(), R.string.me_reminder_permission_denied,
                    Snackbar.LENGTH_LONG).show();
        }
    }

    private void applyReminder(boolean enabled) {
        reminderEnabled = enabled;
        renderReminder();
        viewModel.updatePreferences(level, dailyGoal, reminderEnabled, reminderHour, reminderMinute);
    }

    private boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void renderUser(User user) {
        binding.tvMeDisplayName.setText(user.displayName());
        binding.tvMeNickname.setText(getString(R.string.me_profile_handle,
                user.nickname() == null ? "" : user.nickname()));
        binding.tvMeEmail.setText(user.email());
        binding.tvMeAvatar.setText(initial(user));
    }

    private void renderSettings(Settings settings) {
        if (settings != null) {
            level = settings.level();
            dailyGoal = settings.dailyGoal();
            reminderEnabled = settings.isReminderEnabled();
            reminderHour = settings.reminderMinute() / 60;
            reminderMinute = settings.reminderMinute() % 60;
            settingsLoaded = true;
        }
        renderingReminder = true;
        binding.switchMeReminder.setChecked(reminderEnabled);
        renderingReminder = false;
        // Minor: chưa đọc được cài đặt thì giữ chip/switch ở trạng thái disabled.
        setSettingsEnabled(settingsLoaded);
        renderLevel();
        renderGoal();
        renderReminder();
        viewModel.ensureReminder(settings);
    }

    private void setSettingsEnabled(boolean enabled) {
        float alpha = enabled ? 1f : 0.5f;
        binding.chipMeLevelA1.setEnabled(enabled);
        binding.chipMeLevelA2.setEnabled(enabled);
        binding.chipMeLevelB1.setEnabled(enabled);
        binding.chipMeGoal5.setEnabled(enabled);
        binding.chipMeGoal10.setEnabled(enabled);
        binding.chipMeGoal15.setEnabled(enabled);
        binding.chipMeGoal20.setEnabled(enabled);
        binding.switchMeReminder.setEnabled(enabled);
        binding.rowMeReminderTime.setEnabled(enabled);
        binding.chipMeLevelA1.setAlpha(alpha);
        binding.chipMeLevelA2.setAlpha(alpha);
        binding.chipMeLevelB1.setAlpha(alpha);
        binding.chipMeGoal5.setAlpha(alpha);
        binding.chipMeGoal10.setAlpha(alpha);
        binding.chipMeGoal15.setAlpha(alpha);
        binding.chipMeGoal20.setAlpha(alpha);
        binding.switchMeReminder.setAlpha(alpha);
        binding.rowMeReminderTime.setAlpha(alpha);
    }

    private void renderLevel() {
        binding.chipMeLevelA1.setChecked("A1".equals(level));
        binding.chipMeLevelA2.setChecked("A2".equals(level));
        binding.chipMeLevelB1.setChecked("B1".equals(level));
    }

    private void renderGoal() {
        binding.chipMeGoal5.setChecked(dailyGoal == 5);
        binding.chipMeGoal10.setChecked(dailyGoal == 10);
        binding.chipMeGoal15.setChecked(dailyGoal == 15);
        binding.chipMeGoal20.setChecked(dailyGoal == 20);
    }

    private void renderReminder() {
        String time = String.format(Locale.getDefault(), "%02d:%02d", reminderHour, reminderMinute);
        binding.tvMeReminderTime.setText(time);
        binding.rowMeReminderTime.setEnabled(settingsLoaded && reminderEnabled);
        binding.rowMeReminderTime.setAlpha(settingsLoaded && reminderEnabled ? 1f : 0.5f);
        binding.rowMeReminderTime.setContentDescription(
                getString(R.string.me_reminder_time_a11y, time));
    }

    private void showTimePicker() {
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(reminderHour)
                .setMinute(reminderMinute)
                .setTitleText(R.string.me_reminder_time_label)
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            reminderHour = picker.getHour();
            reminderMinute = picker.getMinute();
            reminderEnabled = true;
            renderingReminder = true;
            binding.switchMeReminder.setChecked(true);
            renderingReminder = false;
            applyReminder(true);
        });
        picker.show(getChildFragmentManager(), TIME_PICKER_TAG);
    }

    private void showProfileDialog() {
        User user = viewModel.user().getValue();
        Context context = requireContext();
        LinearLayout container = dialogContainer(context);
        tilNickname = textField(context, R.string.me_profile_nickname,
                user == null || user.nickname() == null ? "" : user.nickname(), false);
        container.addView(tilNickname, fieldParams(0));
        tilDisplayName = textField(context, R.string.me_profile_display_name,
                user == null || user.displayName() == null ? "" : user.displayName(), false);
        container.addView(tilDisplayName, fieldParams(R.dimen.space_2));

        profileDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.me_profile_edit)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.me_profile_save, null)
                .create();
        profileDialog.setOnShowListener(ignored -> profileDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submitProfile()));
        profileDialog.setOnDismissListener(ignored -> {
            profileDialog = null;
            tilNickname = null;
            tilDisplayName = null;
        });
        profileDialog.show();
    }

    private void submitProfile() {
        if (tilNickname == null || tilDisplayName == null) {
            return;
        }
        tilNickname.setError(null);
        tilDisplayName.setError(null);
        setProfileSaving(true);
        viewModel.updateProfile(text(tilNickname.getEditText()).strip(),
                text(tilDisplayName.getEditText()).strip());
    }

    private void showProfileErrors(String detail) {
        if (detail == null) {
            return;
        }
        if (detail.contains(AccountRules.Field.NICKNAME.name())) {
            tilNickname.setError(getString(R.string.me_profile_nickname_error));
        }
        if (detail.contains(AccountRules.Field.DISPLAY_NAME.name())) {
            tilDisplayName.setError(getString(R.string.me_profile_display_name_error));
        }
    }

    private void setProfileSaving(boolean saving) {
        if (profileDialog != null) {
            profileDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!saving);
        }
    }

    private void closeProfileDialog() {
        if (profileDialog != null && profileDialog.isShowing()) {
            profileDialog.dismiss();
        }
    }

    private void showLogoutConfirm() {
        if (binding == null) {
            return;
        }
        logoutDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.me_logout_title)
                .setMessage(R.string.me_logout_confirm_message)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.me_logout_confirm, null)
                .create();
        logoutDialog.setOnShowListener(ignored -> {
            logoutDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> submitLogout());
            focusSafeButton(logoutDialog.getButton(AlertDialog.BUTTON_NEGATIVE));
        });
        logoutDialog.setOnDismissListener(ignored -> logoutDialog = null);
        logoutDialog.show();
    }

    private void showLogoutPending(int count) {
        if (binding == null) {
            return;
        }
        logoutDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.me_logout_title)
                .setMessage(getResources().getQuantityString(R.plurals.me_logout_pending, count, count))
                .setNegativeButton(R.string.login_switch_stay, null)
                .setPositiveButton(R.string.me_logout_anyway, null)
                .create();
        logoutDialog.setOnShowListener(ignored -> {
            logoutDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> submitLogout());
            focusSafeButton(logoutDialog.getButton(AlertDialog.BUTTON_NEGATIVE));
        });
        logoutDialog.setOnDismissListener(ignored -> logoutDialog = null);
        logoutDialog.show();
    }

    /** Không đọc được số thay đổi chưa đồng bộ: vẫn cảnh báo mất dữ liệu (m-6). */
    private void showLogoutPendingUnknown() {
        if (binding == null) {
            return;
        }
        logoutDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.me_logout_title)
                .setMessage(R.string.misc_logout_pending_unknown)
                .setNegativeButton(R.string.login_switch_stay, null)
                .setPositiveButton(R.string.me_logout_anyway, null)
                .create();
        logoutDialog.setOnShowListener(ignored -> {
            logoutDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> submitLogout());
            focusSafeButton(logoutDialog.getButton(AlertDialog.BUTTON_NEGATIVE));
        });
        logoutDialog.setOnDismissListener(ignored -> logoutDialog = null);
        logoutDialog.show();
    }

    /**
     * Nút an toàn ("Ở lại"/"Huỷ") là nút được focus mặc định: phím Enter hay điều khiển bằng bàn phím
     * không vô tình kích hoạt hành động huỷ dữ liệu. Phải cho focus được cả ở chế độ cảm ứng.
     */
    private static void focusSafeButton(android.widget.Button button) {
        if (button == null) {
            return;
        }
        button.setFocusableInTouchMode(true);
        button.requestFocus();
    }

    /**
     * Chặn bấm hai lần khi đang chờ kết quả đăng xuất; bật lại khi có kết quả.
     */
    private void submitLogout() {
        setLogoutButtonsEnabled(false);
        viewModel.confirmLogout();
    }

    private void setLogoutButtonsEnabled(boolean enabled) {
        if (logoutDialog == null || !logoutDialog.isShowing()) {
            return;
        }
        logoutDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(enabled);
        logoutDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(enabled);
    }

    private void showDeleteDialog() {
        if (!services().sessionStore().hasPassword()) {
            showGoogleDeleteDialog();
            return;
        }
        Context context = requireContext();
        LinearLayout container = dialogContainer(context);
        tilPassword = textField(context, R.string.me_delete_password, "", true);
        container.addView(tilPassword, fieldParams(0));

        deleteDialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.me_delete_title)
                .setMessage(R.string.me_delete_message)
                .setView(container)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.me_delete_confirm, null)
                .create();
        deleteDialog.setOnShowListener(ignored -> deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submitDelete()));
        deleteDialog.setOnDismissListener(ignored -> {
            deleteDialog = null;
            tilPassword = null;
        });
        deleteDialog.show();
    }

    private void submitDelete() {
        if (tilPassword == null) {
            return;
        }
        tilPassword.setError(null);
        String password = text(tilPassword.getEditText());
        if (password.isEmpty()) {
            tilPassword.setError(getString(R.string.me_delete_password_required));
            return;
        }
        deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        viewModel.deleteAccount(password);
    }

    /**
     * Tài khoản tạo bằng Google không có mật khẩu: chọn lại tài khoản Google để lấy ID token mới làm xác nhận.
     */
    private void showGoogleDeleteDialog() {
        tilPassword = null;
        deleteDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.me_delete_title)
                .setMessage(R.string.me_delete_google_message)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.me_delete_google_confirm, null)
                .create();
        deleteDialog.setOnShowListener(ignored -> deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submitGoogleDelete()));
        deleteDialog.setOnDismissListener(ignored -> {
            deleteDialog = null;
            google.cancel();
        });
        deleteDialog.show();
    }

    private void submitGoogleDelete() {
        if (deleteDialog == null) {
            return;
        }
        deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        google.request(requireActivity(), new GoogleSignIn.Callback() {
            @Override
            public void onSuccess(@NonNull String idToken, @NonNull String email) {
                viewModel.deleteAccountWithGoogle(idToken);
            }

            @Override
            public void onCancelled() {
                enableDeleteButton();
            }

            @Override
            public void onError(int message) {
                enableDeleteButton();
                if (binding != null) {
                    Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
                }
            }
        });
    }

    private void enableDeleteButton() {
        if (deleteDialog != null && deleteDialog.isShowing()) {
            deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        }
    }

    private void closeDeleteDialog() {
        if (deleteDialog != null && deleteDialog.isShowing()) {
            deleteDialog.dismiss();
        }
    }

    private void openLogin() {
        if (!isAdded()) {
            return;
        }
        ReminderScheduler.disable(requireContext());
        startActivity(AuthActivity.newLoginTask(requireContext()));
        requireActivity().finish();
    }

    private static String initial(User user) {
        String name = user.displayName() == null ? "" : user.displayName().strip();
        if (name.isEmpty() && user.nickname() != null) {
            name = user.nickname().strip();
        }
        return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.getDefault());
    }

    private static String text(@Nullable EditText input) {
        return input == null || input.getText() == null ? "" : input.getText().toString();
    }

    private LinearLayout dialogContainer(Context context) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = getResources().getDimensionPixelSize(R.dimen.space_4);
        container.setPadding(padding, padding, padding, 0);
        return container;
    }

    private TextInputLayout textField(Context context, int hint, String value, boolean isPassword) {
        TextInputLayout layout = new TextInputLayout(context);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setSingleLine(true);
        if (isPassword) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        input.setText(value);
        layout.setHint(hint);
        layout.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    private LinearLayout.LayoutParams fieldParams(int topMarginDimen) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        if (topMarginDimen != 0) {
            params.topMargin = getResources().getDimensionPixelSize(topMarginDimen);
        }
        return params;
    }
}
