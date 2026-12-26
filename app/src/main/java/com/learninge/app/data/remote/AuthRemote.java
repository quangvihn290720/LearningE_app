package com.learninge.app.data.remote;

import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.data.model.DeviceSession;
import com.learninge.app.domain.rules.AccountRules;
import com.learninge.app.domain.rules.RegisterForm;
import com.learninge.proto.app.v1.AuthServiceGrpc;
import com.learninge.proto.app.v1.AuthSession;
import com.learninge.proto.app.v1.ChangePasswordRequest;
import com.learninge.proto.app.v1.ChangePasswordResponse;
import com.learninge.proto.app.v1.DeleteAccountRequest;
import com.learninge.proto.app.v1.GetMeRequest;
import com.learninge.proto.app.v1.GetMeResponse;
import com.learninge.proto.app.v1.GetResetQuestionRequest;
import com.learninge.proto.app.v1.GetResetQuestionResponse;
import com.learninge.proto.app.v1.GoogleSignInRequest;
import com.learninge.proto.app.v1.ListSessionsRequest;
import com.learninge.proto.app.v1.ListSessionsResponse;
import com.learninge.proto.app.v1.LoginRequest;
import com.learninge.proto.app.v1.LogoutRequest;
import com.learninge.proto.app.v1.RegisterRequest;
import com.learninge.proto.app.v1.ResetPasswordRequest;
import com.learninge.proto.app.v1.RevokeOtherSessionsRequest;
import com.learninge.proto.app.v1.RevokeSessionRequest;
import com.learninge.proto.app.v1.SendVerificationEmailRequest;
import com.learninge.proto.app.v1.SendVerificationEmailResponse;
import com.learninge.proto.app.v1.UpdateMeRequest;
import com.learninge.proto.app.v1.UpdateMeResponse;
import com.learninge.proto.app.v1.User;
import com.learninge.proto.app.v1.VerifyEmailRequest;
import com.learninge.proto.app.v1.VerifyEmailResponse;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Gọi {@code learninge.app.v1.AuthService}. Chạy trên luồng {@code io}.
 */
public class AuthRemote {
    private final GrpcClient client;
    private final String deviceName;

    public AuthRemote(GrpcClient client, String deviceName) {
        this.client = client;
        this.deviceName = deviceName;
    }

    /**
     * RPC Register. {@code turnstileToken} là token Cloudflare Turnstile, rỗng khi bản build không bật Turnstile.
     */
    public Result<RemoteSession> register(RegisterForm form, String turnstileToken) {
        RegisterRequest request = RegisterRequest.newBuilder()
                .setEmail(AccountRules.normalizeEmail(form.email()))
                .setNickname(form.nickname())
                .setDisplayName(form.displayName().strip())
                .setPassword(form.password())
                .setSecurityQuestionId(form.questionId())
                .setSecurityAnswer(form.answer().strip())
                .setDeviceName(deviceName)
                .setTurnstileToken(turnstileToken == null ? "" : turnstileToken)
                .build();
        return toSession(client.call(Rpc.REGISTER, AuthServiceGrpc::newBlockingStub, stub -> stub.register(request)));
    }

    /**
     * RPC Login.
     */
    public Result<RemoteSession> login(String email, String password) {
        LoginRequest request = LoginRequest.newBuilder()
                .setEmail(AccountRules.normalizeEmail(email))
                .setPassword(password)
                .setDeviceName(deviceName)
                .build();
        return toSession(client.call(Rpc.LOGIN, AuthServiceGrpc::newBlockingStub, stub -> stub.login(request)));
    }

    /**
     * Logout: thu hồi token của máy này.
     */
    public Result<Void> logout() {
        Result<?> result = client.call(Rpc.LOGOUT, AuthServiceGrpc::newBlockingStub,
                stub -> stub.logout(LogoutRequest.getDefaultInstance()));
        return result.isOk() ? Result.ok(null) : Result.errorOf(result);
    }

    /**
     * UpdateMe: sửa hồ sơ. Trường null giữ nguyên.
     */
    public Result<RemoteProfile> updateMe(String nickname, String displayName) {
        UpdateMeRequest.Builder request = UpdateMeRequest.newBuilder();
        if (nickname != null) {
            request.setNickname(nickname);
        }
        if (displayName != null) {
            request.setDisplayName(displayName);
        }
        Result<UpdateMeResponse> result = client.call(Rpc.UPDATE_ME, AuthServiceGrpc::newBlockingStub,
                stub -> stub.updateMe(request.build()));
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        return toProfile(result.value.getUser());
    }

    /**
     * DeleteAccount: xóa tài khoản vĩnh viễn. Tài khoản có mật khẩu gửi {@code password}; tài khoản chỉ có
     * Google gửi {@code googleIdToken} vừa lấy. Trường không dùng để null.
     */
    public Result<Void> deleteAccount(String password, String googleIdToken) {
        DeleteAccountRequest.Builder builder = DeleteAccountRequest.newBuilder();
        if (password != null) {
            builder.setPassword(password);
        }
        if (googleIdToken != null) {
            builder.setGoogleIdToken(googleIdToken);
        }
        DeleteAccountRequest request = builder.build();
        Result<?> result = client.call(Rpc.DELETE_ACCOUNT, AuthServiceGrpc::newBlockingStub,
                stub -> stub.deleteAccount(request));
        return result.isOk() ? Result.ok(null) : Result.errorOf(result);
    }

    /**
     * ListSessions: các máy đang đăng nhập, dùng gần nhất trước.
     */
    public Result<List<DeviceSession>> sessions() {
        Result<ListSessionsResponse> response = client.call(Rpc.LIST_SESSIONS, AuthServiceGrpc::newBlockingStub,
                stub -> stub.listSessions(ListSessionsRequest.getDefaultInstance()));
        if (!response.isOk()) {
            return Result.errorOf(response);
        }
        return Result.ok(response.value.getSessionsList().stream().map(session -> new DeviceSession(session.getId(),
                session.getDeviceName(), session.getCreatedAtMs(),
                session.getLastUsedAtMs() == 0 ? null : session.getLastUsedAtMs(), session.getCurrent()))
                .collect(Collectors.toList()));
    }

    /**
     * RPC RevokeSession.
     */
    public Result<Void> revokeSession(long id) {
        RevokeSessionRequest request = RevokeSessionRequest.newBuilder().setId(id).build();
        Result<?> result = client.call(Rpc.REVOKE_SESSION, AuthServiceGrpc::newBlockingStub,
                stub -> stub.revokeSession(request));
        return result.isOk() ? Result.ok(null) : Result.errorOf(result);
    }

    /**
     * RPC RevokeOtherSessions.
     */
    public Result<Void> revokeOtherSessions() {
        Result<?> result = client.call(Rpc.REVOKE_OTHER_SESSIONS, AuthServiceGrpc::newBlockingStub,
                stub -> stub.revokeOtherSessions(RevokeOtherSessionsRequest.getDefaultInstance()));
        return result.isOk() ? Result.ok(null) : Result.errorOf(result);
    }

    /** ChangePassword: đổi mật khẩu. Server thu hồi mọi token cũ, kể cả của máy này, và trả token mới. */
    public Result<RemoteToken> changePassword(String current, String newPassword) {
        ChangePasswordRequest request = ChangePasswordRequest.newBuilder()
                .setCurrentPassword(current)
                .setNewPassword(newPassword)
                .setDeviceName(deviceName)
                .build();
        Result<ChangePasswordResponse> result = client.call(Rpc.CHANGE_PASSWORD,
                AuthServiceGrpc::newBlockingStub, stub -> stub.changePassword(request));
        if (!result.isOk()) return Result.errorOf(result);
        if (result.value.getToken().isEmpty()) return Result.error(ErrorCode.BAD_RESPONSE);
        return Result.ok(new RemoteToken(result.value.getToken(), result.value.getExpiresAtMs()));
    }

    /** GetResetQuestion: lấy câu hỏi bảo mật theo email. */
    public Result<Integer> getResetQuestion(String email) {
        GetResetQuestionRequest request = GetResetQuestionRequest.newBuilder()
                .setEmail(AccountRules.normalizeEmail(email))
                .build();
        Result<GetResetQuestionResponse> result = client.call(Rpc.GET_RESET_QUESTION,
                AuthServiceGrpc::newBlockingStub, stub -> stub.getResetQuestion(request));
        if (!result.isOk()) return Result.errorOf(result);
        return Result.ok(result.value.getSecurityQuestionId());
    }

    /** ResetPassword: đặt lại mật khẩu, trả session mới. */
    public Result<RemoteSession> resetPassword(String email, String answer, String newPassword) {
        ResetPasswordRequest request = ResetPasswordRequest.newBuilder()
                .setEmail(AccountRules.normalizeEmail(email))
                .setSecurityAnswer(answer)
                .setNewPassword(newPassword)
                .setDeviceName(deviceName)
                .build();
        return toSession(client.call(Rpc.RESET_PASSWORD, AuthServiceGrpc::newBlockingStub,
                stub -> stub.resetPassword(request)));
    }

    /**
     * SignInWithGoogle: đăng nhập hoặc tạo tài khoản bằng ID token của Google (Credential Manager).
     */
    public Result<RemoteSession> signInWithGoogle(String idToken) {
        GoogleSignInRequest request = GoogleSignInRequest.newBuilder()
                .setIdToken(idToken)
                .setDeviceName(deviceName)
                .build();
        return toSession(client.call(Rpc.SIGN_IN_WITH_GOOGLE, AuthServiceGrpc::newBlockingStub,
                stub -> stub.signInWithGoogle(request)));
    }

    /**
     * SendVerificationEmail: gửi mã 6 chữ số tới email của tài khoản.
     */
    public Result<VerificationEmail> sendVerificationEmail() {
        Result<SendVerificationEmailResponse> result = client.call(Rpc.SEND_VERIFICATION_EMAIL,
                AuthServiceGrpc::newBlockingStub,
                stub -> stub.sendVerificationEmail(SendVerificationEmailRequest.getDefaultInstance()));
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        SendVerificationEmailResponse response = result.value;
        return Result.ok(new VerificationEmail(response.getResendAfterSeconds(), response.getCodeTtlSeconds(),
                response.getAlreadyVerified()));
    }

    /**
     * VerifyEmail: gửi mã người dùng nhập, trả hồ sơ mới (email_verified = true).
     */
    public Result<RemoteProfile> verifyEmail(String code) {
        VerifyEmailRequest request = VerifyEmailRequest.newBuilder().setCode(code).build();
        Result<VerifyEmailResponse> result = client.call(Rpc.VERIFY_EMAIL, AuthServiceGrpc::newBlockingStub,
                stub -> stub.verifyEmail(request));
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        return toProfile(result.value.getUser());
    }

    /**
     * GetMe: hồ sơ hiện tại, dùng để biết email đã được xác thực ở máy khác chưa.
     */
    public Result<RemoteProfile> getMe() {
        Result<GetMeResponse> result = client.call(Rpc.GET_ME, AuthServiceGrpc::newBlockingStub,
                stub -> stub.getMe(GetMeRequest.getDefaultInstance()));
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        return toProfile(result.value.getUser());
    }

    private static Result<RemoteProfile> toProfile(User user) {
        if (user.getEmail().isEmpty()) {
            return Result.error(ErrorCode.BAD_RESPONSE);
        }
        return Result.ok(new RemoteProfile(user.getEmail(), user.getNickname(), user.getDisplayName(),
                user.getEmailVerified(), hasPassword(user), user.getGoogleLinked()));
    }

    // Tài khoản không có mật khẩu thì chắc chắn đã liên kết Google; server cũ không gửi hai trường này
    // (đều false) thì coi như có mật khẩu để không ẩn Đổi mật khẩu nhầm.
    private static boolean hasPassword(User user) {
        return user.getHasPassword() || !user.getGoogleLinked();
    }

    private static Result<RemoteSession> toSession(Result<AuthSession> result) {
        if (!result.isOk()) {
            return Result.errorOf(result);
        }
        AuthSession session = result.value;
        User user = session.getUser();
        if (session.getToken().isEmpty() || user.getId().isEmpty()) {
            return Result.error(ErrorCode.BAD_RESPONSE);
        }
        return Result.ok(new RemoteSession(session.getToken(), session.getExpiresAtMs(), user.getId(),
                user.getEmail(), user.getNickname(), user.getDisplayName(), user.getCreatedAtMs(),
                user.getEmailVerified(), hasPassword(user), user.getGoogleLinked()));
    }
}
