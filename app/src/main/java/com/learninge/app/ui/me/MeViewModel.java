package com.learninge.app.ui.me;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.SQLException;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.core.SessionStore;
import com.learninge.app.data.model.Settings;
import com.learninge.app.data.model.User;
import com.learninge.app.reminder.ReminderScheduler;
import com.learninge.app.ui.common.BaseViewModel;

import java.util.Locale;

/**
 * Tôi: hồ sơ, cài đặt học và thao tác tài khoản.
 */
public class MeViewModel extends BaseViewModel {
    /** Giá trị của {@link #logoutPrompt()} khi chưa có thay đổi nào chờ đồng bộ. */
    static final int PROMPT_CONFIRM = -1;
    /** Không đọc được số thay đổi chưa đồng bộ: vẫn cảnh báo an toàn (m-6). */
    static final int PROMPT_UNKNOWN = -2;

    private static final String PREFS_SETUP = "setup";

    private final MutableLiveData<User> user = new MutableLiveData<>();
    private final MutableLiveData<Settings> settings = new MutableLiveData<>();
    private final MutableLiveData<Result<User>> profileResult = new MutableLiveData<>();
    private final MutableLiveData<Result<Void>> logoutResult = new MutableLiveData<>();
    private final MutableLiveData<Result<Void>> deleteResult = new MutableLiveData<>();
    private final MutableLiveData<Integer> logoutPrompt = new MutableLiveData<>();
    private final MutableLiveData<ErrorCode> settingsError = new MutableLiveData<>();

    private boolean awaitingProfile;
    private boolean awaitingDelete;
    private boolean awaitingLogout;

    public MeViewModel(@NonNull Application application) {
        super(application);
    }

    LiveData<User> user() {
        return user;
    }

    LiveData<Settings> settings() {
        return settings;
    }

    LiveData<Result<User>> profileResult() {
        return profileResult;
    }

    LiveData<Result<Void>> logoutResult() {
        return logoutResult;
    }

    LiveData<Result<Void>> deleteResult() {
        return deleteResult;
    }

    /**
     * {@link #PROMPT_CONFIRM} khi đăng xuất được, hoặc số thay đổi chưa đồng bộ cần cảnh báo.
     */
    LiveData<Integer> logoutPrompt() {
        return logoutPrompt;
    }

    LiveData<ErrorCode> settingsError() {
        return settingsError;
    }

    /**
     * Đọc một lần rồi xóa, để xoay màn hình không hiện lại hộp thoại đã xử lý.
     */
    Integer consumeLogoutPrompt() {
        Integer value = logoutPrompt.getValue();
        if (value != null) {
            logoutPrompt.setValue(null);
        }
        return value;
    }

    boolean consumeProfile() {
        boolean value = awaitingProfile;
        awaitingProfile = false;
        return value;
    }

    boolean consumeDelete() {
        boolean value = awaitingDelete;
        awaitingDelete = false;
        return value;
    }

    boolean consumeLogout() {
        boolean value = awaitingLogout;
        awaitingLogout = false;
        return value;
    }

    ErrorCode consumeSettingsError() {
        ErrorCode value = settingsError.getValue();
        if (value != null) {
            settingsError.setValue(null);
        }
        return value;
    }

    void load() {
        long userId = services.sessionStore().userId();
        if (userId == SessionStore.NO_USER) {
            return;
        }
        services.executors().dbRead().execute(() -> {
            user.postValue(services.accountRepository().findById(userId));
            settings.postValue(services.accountRepository().findSettings(userId));
        });
    }

    void updateProfile(String nickname, String displayName) {
        awaitingProfile = true;
        services.executors().io().execute(() -> {
            Result<User> result = services.authService().updateProfile(nickname, displayName);
            if (result.isOk()) {
                user.postValue(result.value);
            }
            profileResult.postValue(result);
        });
    }

    /**
     * Ghi cài đặt vào CSDL, đồng bộ sang prefs "setup" mà {@link ReminderScheduler} đọc, rồi đặt lại báo thức.
     */
    void updatePreferences(String level, int dailyGoal, boolean reminderEnabled, int hour, int minute) {
        long userId = services.sessionStore().userId();
        if (userId == SessionStore.NO_USER) {
            return;
        }
        services.executors().dbWrite().execute(() -> {
            try {
                services.accountRepository().updatePreferences(userId, level, dailyGoal, reminderEnabled,
                        hour * 60 + minute, services.clock().millis());
                getApplication().getSharedPreferences(PREFS_SETUP, Context.MODE_PRIVATE).edit()
                        .putString("level", level)
                        .putInt("daily_goal", dailyGoal)
                        .putBoolean("reminder", reminderEnabled)
                        .putString("reminder_time", timeText(hour, minute))
                        .apply();
                if (reminderEnabled) {
                    ReminderScheduler.schedule(getApplication(), hour, minute);
                } else {
                    ReminderScheduler.cancel(getApplication());
                }
                settings.postValue(services.accountRepository().findSettings(userId));
            } catch (SQLException failed) {
                settingsError.postValue(ErrorCode.DB);
            }
        });
    }

    /**
     * Bảo đảm prefs "setup" và alarm khớp với cài đặt trong CSDL, kể cả khi người dùng
     * chưa từng đi qua màn thiết lập. Không ghi CSDL nên không tạo vòng lặp observer.
     */
    void ensureReminder(Settings settings) {
        if (settings == null) {
            return;
        }
        // (d) Khách không đặt nhắc học.
        if (services.sessionStore().isGuest()) {
            return;
        }
        int hour = settings.reminderMinute() / 60;
        int minute = settings.reminderMinute() % 60;
        // (c) Thiếu quyền thông báo thì prefs phải là false, để ReminderReceiver/BootReceiver không đặt lại.
        boolean effective = settings.isReminderEnabled() && canPostNotifications();
        getApplication().getSharedPreferences(PREFS_SETUP, Context.MODE_PRIVATE).edit()
                .putString("level", settings.level())
                .putInt("daily_goal", settings.dailyGoal())
                .putBoolean("reminder", effective)
                .putString("reminder_time", timeText(hour, minute))
                .apply();
        if (effective) {
            ReminderScheduler.schedule(getApplication(), hour, minute);
        } else {
            ReminderScheduler.cancel(getApplication());
        }
    }

    private boolean canPostNotifications() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(getApplication(),
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Chỉ đăng xuất khi không còn thay đổi chờ đồng bộ, hoặc người dùng xác nhận mất chúng.
     */
    void requestLogout() {
        services.executors().io().execute(() -> {
            long userId = services.sessionStore().userId();
            int pending = 0;
            try {
                if (userId != SessionStore.NO_USER) {
                    pending = services.accountRepository().countPending(userId);
                }
            } catch (SQLException failed) {
                pending = PROMPT_UNKNOWN;
            }
            if (pending == PROMPT_UNKNOWN) {
                logoutPrompt.postValue(PROMPT_UNKNOWN);
                return;
            }
            if (pending > 0 && services.networkMonitor().isOnline()) {
                services.syncManager().syncNow();
                int remaining = pending;
                try {
                    remaining = services.accountRepository().countPending(userId);
                } catch (SQLException ignored) {
                    // Giữ số đã đọc trước khi đồng bộ để vẫn cảnh báo được.
                }
                if (remaining == 0) {
                    performLogout();
                    return;
                }
                logoutPrompt.postValue(remaining);
                return;
            }
            logoutPrompt.postValue(pending > 0 ? pending : PROMPT_CONFIRM);
        });
    }

    /**
     * Người dùng đã xác nhận đăng xuất (kể cả khi còn thay đổi chưa đồng bộ).
     */
    void confirmLogout() {
        services.executors().io().execute(this::performLogout);
    }

    private void performLogout() {
        awaitingLogout = true;
        logoutResult.postValue(services.authService().logout());
    }

    void deleteAccount(String password) {
        awaitingDelete = true;
        services.executors().io().execute(() ->
                deleteResult.postValue(services.authService().deleteAccount(password)));
    }

    /** Tài khoản chỉ có Google: xác nhận xóa bằng ID token vừa lấy. */
    void deleteAccountWithGoogle(String googleIdToken) {
        awaitingDelete = true;
        services.executors().io().execute(() ->
                deleteResult.postValue(services.authService().deleteAccountWithGoogle(googleIdToken)));
    }

    private static String timeText(int hour, int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", hour, minute);
    }
}
