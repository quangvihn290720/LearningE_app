package com.learninge.app.data.remote;

/**
 * Hồ sơ máy chủ trả (UpdateMe, VerifyEmail, GetMe), dạng model của app.
 */
public record RemoteProfile(String email, String nickname, String displayName, boolean emailVerified,
                            boolean hasPassword, boolean googleLinked) {
}
