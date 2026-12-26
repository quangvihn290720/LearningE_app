package com.learninge.app.domain;

import android.database.SQLException;

import com.learninge.app.core.AppExecutors;
import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.core.SessionStore;
import com.learninge.app.data.model.DeviceSession;
import com.learninge.app.data.model.User;
import com.learninge.app.data.remote.AuthRemote;
import com.learninge.app.data.remote.RemoteProfile;
import com.learninge.app.data.remote.RemoteSession;
import com.learninge.app.data.remote.RemoteToken;
import com.learninge.app.data.remote.TokenStore;
import com.learninge.app.data.remote.VerificationEmail;
import com.learninge.app.data.repo.AccountRepository;
import com.learninge.app.domain.rules.AccountRules;
import com.learninge.app.domain.rules.RegisterForm;
import com.learninge.app.domain.rules.ResendCountdown;
import com.learninge.app.domain.rules.VerificationCodeRules;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Tài khoản qua máy chủ. Mọi phương thức chặn, gọi trên luồng {@code io}.
 */
public class AuthService {
    /** Register đã tự gửi mã nhưng không báo thời gian chờ: đếm ngược như lần gửi đầu. */
    public static final int RESEND_AFTER_REGISTER_SECONDS = 60;
    /** detail của lỗi VALIDATION khi mã xác thực sai định dạng. */
    public static final String FIELD_CODE = "CODE";

    private final Supplier<AuthRemote> remote;
    private final AccountRepository accounts;
    private final TokenStore tokens;
    private final SessionStore session;
    private final AppExecutors executors;
    private final Clock clock;

    public AuthService(Supplier<AuthRemote> remote, AccountRepository accounts, TokenStore tokens,
                       SessionStore session, AppExecutors executors, Clock clock) {
        this.remote = remote;
        this.accounts = accounts;
        this.tokens = tokens;
        this.session = session;
        this.executors = executors;
        this.clock = clock;
    }

    /**
     * {@code detail} của lỗi VALIDATION là các trường sai, vd "EMAIL,PASSWORD". {@code turnstileToken} là token
     * Cloudflare Turnstile (rỗng khi không bật); máy chủ từ chối thì trả TURNSTILE_FAILED.
     */
    public Result<User> register(RegisterForm form, String turnstileToken) {
        Set<AccountRules.Field> errors = AccountRules.checkRegister(form);
        if (!errors.isEmpty()) {
            return invalid(errors);
        }
        Result<User> user = complete(remote.get().register(form, turnstileToken));
        if (user.isOk() && session.needsEmailVerification()) {
            // Máy chủ đã gửi mã khi đăng ký.
            session.setResendAvailableAt(
                    ResendCountdown.after(RESEND_AFTER_REGISTER_SECONDS, clock).availableAtMillis());
        }
        return user;
    }

    public Result<User> login(String email, String password) {
        Set<AccountRules.Field> errors = AccountRules.checkLogin(email, password);
        if (!errors.isEmpty()) {
            return invalid(errors);
        }
        return complete(remote.get().login(email, password));
    }

    /**
     * SignInWithGoogle: {@code idToken} lấy từ Credential Manager. Máy chủ tạo tài khoản hoặc liên kết vào tài
     * khoản có cùng email. Nơi gọi hỏi trước nếu mất thay đổi chưa đồng bộ ({@link #pendingLostBySwitchingTo}).
     */
    public Result<User> signInWithGoogle(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            return Result.error(ErrorCode.GOOGLE_TOKEN_INVALID);
        }
        return complete(remote.get().signInWithGoogle(idToken));
    }

    /**
     * Tài khoản đang đăng nhập chưa xác thực email (Khách thì không cần).
     */
    public boolean needsEmailVerification() {
        return session.needsEmailVerification();
    }

    /** Khi nào được gửi lại mã xác thực. */
    public ResendCountdown resendCountdown() {
        return new ResendCountdown(session.resendAvailableAt());
    }

    /** false: tài khoản chỉ có Google, không có mật khẩu. */
    public boolean hasPassword() {
        return session.hasPassword();
    }

    /**
     * SendVerificationEmail: gửi mã mới. Email đã xác thực (ví dụ ở máy khác) thì ghi nhận luôn. Gửi quá sớm thì
     * RATE_LIMITED, {@code detail} là số giây chờ, đồng hồ đếm ngược cũng được cập nhật theo.
     */
    public Result<VerificationEmail> sendVerificationEmail() {
        Result<VerificationEmail> result = remote.get().sendVerificationEmail();
        if (result.isOk()) {
            if (result.value.alreadyVerified()) {
                session.setEmailVerified(true);
                session.setResendAvailableAt(0);
            } else {
                session.setResendAvailableAt(
                        ResendCountdown.after(result.value.resendAfterSeconds(), clock).availableAtMillis());
            }
        } else if (result.error == ErrorCode.RATE_LIMITED) {
            session.setResendAvailableAt(ResendCountdown.after(result.detailAsInt(60), clock).availableAtMillis());
        }
        return result;
    }

    /**
     * VerifyEmail: kiểm tra định dạng trên máy (6 chữ số) rồi gửi. Lỗi định dạng là VALIDATION với
     * {@code detail} = {@link #FIELD_CODE}.
     */
    public Result<Void> verifyEmail(String rawCode) {
        String code = VerificationCodeRules.normalize(rawCode);
        if (!VerificationCodeRules.isValid(code)) {
            return Result.error(ErrorCode.VALIDATION, FIELD_CODE);
        }
        Result<RemoteProfile> result = remote.get().verifyEmail(code);
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        saveFlags(session.userId(), result.value);
        // Server trả user chưa xác thực là trả sai; vẫn coi như xong để không kẹt người dùng ở màn nhập mã.
        session.setEmailVerified(true);
        session.setResendAvailableAt(0);
        return Result.ok(null);
    }

    /**
     * GetMe: đọc lại cờ tài khoản (ví dụ email vừa được xác thực ở máy khác). Trả về còn cần xác thực hay không.
     */
    public Result<Boolean> refreshAccount() {
        long userId = session.userId();
        Result<RemoteProfile> result = remote.get().getMe();
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        if (session.isSignedIn() && session.userId() == userId) {
            saveFlags(userId, result.value);
        }
        return Result.ok(session.needsEmailVerification());
    }

    /**
     * Kích hoạt chế độ Khách: tạo tài khoản cục bộ để học offline không cần mạng/đăng nhập.
     */
    public User enterGuestMode() {
        User guest = accounts.ensureGuestUser(clock.millis());
        session.enterGuest(guest.id());
        return guest;
    }

    /**
     * Thu hồi token và xóa dữ liệu người dùng trên máy. Nơi gọi phải đẩy hết hoặc hỏi người dùng trước.
     */
    public Result<Void> logout() {
        long userId = session.userId();
        // Không gọi được Logout thì vẫn đăng xuất: token trên máy bị xóa, token trên server tự hết hạn.
        remote.get().logout();
        return finishLocalDeletion(userId, false);
    }

    /**
     * UpdateMe: sửa hồ sơ. Máy chủ nhận trước rồi mới cập nhật bản trên máy.
     */
    public Result<User> updateProfile(String nickname, String displayName) {
        Set<AccountRules.Field> errors = AccountRules.checkProfile(nickname, displayName);
        if (!errors.isEmpty()) {
            return invalid(errors);
        }
        Result<RemoteProfile> result = remote.get().updateMe(nickname, displayName);
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        long userId = session.userId();
        saveFlags(userId, result.value);
        return write(() -> {
            accounts.updateProfile(userId, result.value.nickname(), result.value.displayName());
            return accounts.findById(userId);
        });
    }

    /**
     * DeleteAccount: xóa tài khoản có mật khẩu. Chỉ xóa dữ liệu trên máy khi máy chủ đã xóa xong.
     */
    public Result<Void> deleteAccount(String password) {
        if (password.isEmpty()) {
            return Result.error(ErrorCode.VALIDATION, AccountRules.Field.PASSWORD.name());
        }
        return delete(password, null);
    }

    /**
     * DeleteAccount cho tài khoản chỉ có Google ({@link #hasPassword()} = false): xác nhận bằng ID token vừa lấy.
     */
    public Result<Void> deleteAccountWithGoogle(String googleIdToken) {
        if (googleIdToken == null || googleIdToken.isBlank()) {
            return Result.error(ErrorCode.GOOGLE_TOKEN_INVALID);
        }
        return delete(null, googleIdToken);
    }

    private Result<Void> delete(String password, String googleIdToken) {
        long userId = session.userId();
        Result<Void> result = remote.get().deleteAccount(password, googleIdToken);
        // Server đã xoá thì lần thử lại (khi xoá CSDL lỗi) vẫn coi là thành công.
        if (!result.isOk() && result.error != ErrorCode.NOT_FOUND) {
            return result;
        }
        return finishLocalDeletion(userId, true);
    }

    /**
     * Xoá dữ liệu cục bộ trước khi mất token/phiên. Nếu xoá lỗi thì giữ phiên để thử
     * lại; với DeleteAccount còn ghi cờ bền để tự xoá ở lần mở app sau.
     */
    private Result<Void> finishLocalDeletion(long userId, boolean markPendingOnFailure) {
        Result<Void> cleanup = write(() -> {
            accounts.delete(userId);
            return null;
        });
        if (!cleanup.isOk()) {
            if (markPendingOnFailure && userId != SessionStore.NO_USER) {
                session.markCleanupPending(userId);
            }
            return cleanup;
        }
        tokens.clear();
        session.signOut();
        session.clearCleanupPending();
        return cleanup;
    }

    /** DeleteAccount: thử lại phần xoá cục bộ còn dở từ lần trước khi app khởi động. */
    public void retryPendingCleanup() {
        long userId = session.cleanupPendingUserId();
        if (userId == SessionStore.NO_USER) {
            return;
        }
        Result<Void> cleanup = write(() -> {
            accounts.delete(userId);
            return null;
        });
        if (!cleanup.isOk()) {
            return;
        }
        session.clearCleanupPending();
        // Không đăng xuất người khác nếu họ đã đăng nhập vào tài khoản mới sau lần xoá lỗi.
        if (!session.hasSession() || session.userId() == userId) {
            tokens.clear();
            session.signOut();
        }
    }

    /**
     * Các máy đang đăng nhập tài khoản này, dùng gần nhất trước.
     */
    public Result<List<DeviceSession>> sessions() {
        return remote.get().sessions();
    }

    /**
     * Đăng xuất một máy khác. Phiên đã hết trước đó cũng là thành công.
     */
    public Result<Void> revokeSession(long id) {
        Result<Void> result = remote.get().revokeSession(id);
        return result.error == ErrorCode.NOT_FOUND ? Result.ok(null) : result;
    }

    public Result<Void> revokeOtherSessions() {
        return remote.get().revokeOtherSessions();
    }

    /** ChangePassword: đổi mật khẩu. */
    public Result<Void> changePassword(String current, String newPassword) {
        if (current.isBlank())
            return Result.error(ErrorCode.VALIDATION, "CURRENT_PASSWORD");
        if (!AccountRules.isPassword(newPassword))
            return Result.error(ErrorCode.VALIDATION, AccountRules.Field.PASSWORD.name());
        Result<RemoteToken> result = remote.get().changePassword(current, newPassword);
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        // Token cũ đã bị thu hồi: không lưu token mới thì lần gọi server kế tiếp sẽ đăng xuất người dùng.
        tokens.save(result.value.token(), result.value.expiresAtMillis());
        return Result.ok(null);
    }

    /** GetResetQuestion: lấy câu hỏi bảo mật theo email (màn quên mật khẩu). */
    public Result<Integer> getResetQuestion(String email) {
        if (!AccountRules.isEmail(email))
            return Result.error(ErrorCode.VALIDATION, AccountRules.Field.EMAIL.name());
        return remote.get().getResetQuestion(email);
    }

    /** ResetPassword: đặt lại mật khẩu và đăng nhập luôn. */
    public Result<User> resetPassword(String email, String answer, String newPassword) {
        if (!AccountRules.isAnswer(answer))
            return Result.error(ErrorCode.VALIDATION, AccountRules.Field.ANSWER.name());
        if (!AccountRules.isPassword(newPassword))
            return Result.error(ErrorCode.VALIDATION, AccountRules.Field.PASSWORD.name());
        return complete(remote.get().resetPassword(email, answer, newPassword));
    }

    public Result<User> currentUser() {
        User user = session.isSignedIn() ? accounts.findById(session.userId()) : null;
        return user == null ? Result.error(ErrorCode.NOT_FOUND) : Result.ok(user);
    }

    /**
     * Email của tài khoản còn dữ liệu trên máy, để điền sẵn ở màn đăng nhập; null nếu không có hoặc là khách
     * (email của khách chỉ dùng nội bộ).
     */
    public String lastEmail() {
        User last = accounts.findLast();
        return last == null || AccountRepository.GUEST_EMAIL.equals(last.email()) ? null : last.email();
    }

    /**
     * Số thay đổi chưa đồng bộ sẽ mất nếu đăng nhập bằng tài khoản khác với tài khoản còn dữ liệu trên máy.
     */
    public int pendingLostBySwitchingTo(String email) {
        User last = accounts.findLast();
        boolean isOther = last != null && !last.email().equals(AccountRules.normalizeEmail(email));
        return isOther ? accounts.countPending(last.id()) : 0;
    }

    /**
     * Máy chủ từ chối phiên: hết hạn thì giữ dữ liệu, tài khoản đã xóa thì xóa luôn dữ liệu trên máy.
     */
    public void endSession(ErrorCode reason) {
        long userId = session.userId();
        if (reason == ErrorCode.ACCOUNT_DELETED) {
            Result<Void> cleanup = write(() -> {
                accounts.delete(userId);
                return null;
            });
            if (!cleanup.isOk() && userId != SessionStore.NO_USER) {
                session.markCleanupPending(userId);
            }
        }
        tokens.clear();
        session.signOut();
    }

    private Result<User> complete(Result<RemoteSession> result) {
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        RemoteSession remoteSession = result.value;
        Result<User> saved = write(() -> accounts.signIn(remoteSession, clock.millis()));
        if (saved.isOk()) {
            tokens.save(remoteSession.token(), remoteSession.expiresAtMillis());
            // Cờ trước, phiên sau: màn hình khởi động đọc phiên rồi đọc cờ.
            session.saveAccountFlags(saved.value.id(), remoteSession.emailVerified(), remoteSession.hasPassword(),
                    remoteSession.googleLinked());
            session.signIn(saved.value.id());
        }
        return saved;
    }

    private void saveFlags(long userId, RemoteProfile profile) {
        if (userId != SessionStore.NO_USER) {
            session.saveAccountFlags(userId, profile.emailVerified(), profile.hasPassword(), profile.googleLinked());
        }
    }

    private <T> Result<T> write(Supplier<T> task) {
        try {
            return Result.ok(executors.write(task));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    private static Result<User> invalid(Set<AccountRules.Field> errors) {
        return Result.error(ErrorCode.VALIDATION, errors.stream().map(Enum::name).collect(Collectors.joining(",")));
    }
}
