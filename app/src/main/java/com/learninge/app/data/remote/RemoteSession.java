package com.learninge.app.data.remote;

/**
 * Phiên máy chủ cấp sau khi đăng ký/đăng nhập, dạng model của app.
 *
 * @param emailVerified false thì phải nhập mã xác thực email trước khi đồng bộ và xem bảng xếp hạng
 * @param hasPassword   false: tài khoản tạo bằng Google, không có mật khẩu
 * @param googleLinked  tài khoản đã liên kết Google
 */
public record RemoteSession(String token, long expiresAtMillis, String userId, String email, String nickname,
                            String displayName, long createdAtMillis, boolean emailVerified, boolean hasPassword,
                            boolean googleLinked) {

    @Override
    public String toString() {
        // Không để token lọt vào log.
        return "RemoteSession";
    }
}
