package com.learninge.app.ui.common;

import android.app.Activity;
import android.os.CancellationSignal;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.learninge.app.BuildConfig;
import com.learninge.app.R;

/**
 * Lấy ID token Google qua Credential Manager (nút "Đăng nhập với Google"). Token gửi lên máy chủ kiểm tra; app
 * không tự tin token. Mỗi màn hình giữ một đối tượng và gọi {@link #cancel()} khi hủy view.
 */
public final class GoogleSignIn {

    /** Kết quả trả về trên luồng giao diện. */
    public interface Callback {
        /**
         * @param email email Google người dùng chọn, để hỏi trước khi đổi tài khoản trên máy
         */
        void onSuccess(@NonNull String idToken, @NonNull String email);

        /** Người dùng đóng bảng chọn tài khoản: không báo lỗi. */
        void onCancelled();

        void onError(@StringRes int message);
    }

    private CancellationSignal pending;

    /**
     * Có Web client ID của máy chủ thì mới hiện nút Google.
     */
    public static boolean isConfigured() {
        return !BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty();
    }

    /**
     * Mở bảng chọn tài khoản Google. Gọi lại khi đang mở thì hủy lần trước.
     */
    public void request(@NonNull Activity activity, @NonNull Callback callback) {
        cancel();
        if (!isConfigured()) {
            callback.onError(R.string.error_google_sign_in_disabled);
            return;
        }
        // Luồng bấm nút: luôn hiện bảng chọn tài khoản, kể cả tài khoản chưa từng dùng với app.
        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build();
        CancellationSignal signal = new CancellationSignal();
        pending = signal;
        CredentialManager.create(activity).getCredentialAsync(activity, request, signal,
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        if (finish(signal)) {
                            handle(response.getCredential(), callback);
                        }
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException failure) {
                        if (!finish(signal)) {
                            return;
                        }
                        if (failure instanceof GetCredentialCancellationException) {
                            callback.onCancelled();
                        } else if (failure instanceof NoCredentialException) {
                            callback.onError(R.string.google_no_account);
                        } else {
                            callback.onError(R.string.google_failed);
                        }
                    }
                });
    }

    /**
     * Hủy yêu cầu đang chờ, kết quả đến sau bị bỏ qua.
     */
    public void cancel() {
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
    }

    // false nếu yêu cầu đã bị hủy (view đã hủy hoặc có yêu cầu mới).
    private boolean finish(CancellationSignal signal) {
        if (signal.isCanceled() || pending != signal) {
            return false;
        }
        pending = null;
        return true;
    }

    private static void handle(Credential credential, Callback callback) {
        if (!(credential instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            callback.onError(R.string.google_failed);
            return;
        }
        GoogleIdTokenCredential google;
        try {
            google = GoogleIdTokenCredential.createFrom(credential.getData());
        } catch (Exception unreadable) {
            // GoogleIdTokenParsingException: thư viện googleid có thể cần cập nhật.
            callback.onError(R.string.google_failed);
            return;
        }
        callback.onSuccess(google.getIdToken(), google.getId());
    }
}
