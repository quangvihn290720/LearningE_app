package com.learninge.app.domain.rules;

/**
 * Mã xác thực email: đúng 6 chữ số. Chuẩn hóa trước khi gửi để người dùng dán "123 456", "123-456"
 * hay chữ số toàn chiều rộng (bàn phím IME) vẫn được. Server kiểm lại.
 */
public final class VerificationCodeRules {
    public static final int LENGTH = 6;

    private VerificationCodeRules() {
    }

    /**
     * Bỏ khoảng trắng và dấu gạch, đổi chữ số toàn chiều rộng (０–９) sang ASCII. Ký tự khác giữ nguyên để
     * {@link #isValid} báo sai, không âm thầm bỏ đi.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder code = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || isDash(c)) {
                continue;
            }
            if (c >= '\uFF10' && c <= '\uFF19') {
                code.append((char) ('0' + (c - '\uFF10')));
            } else {
                code.append(c);
            }
        }
        return code.toString();
    }

    /**
     * Đúng {@value #LENGTH} chữ số ASCII. Gọi sau {@link #normalize}.
     */
    public static boolean isValid(String code) {
        if (code == null || code.length() != LENGTH) {
            return false;
        }
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    // '-', gạch nối/gạch ngang Unicode (U+2010..U+2015), dấu trừ (U+2212), gạch toàn chiều rộng (U+FF0D).
    private static boolean isDash(char c) {
        return c == '-' || (c >= '\u2010' && c <= '\u2015') || c == '\u2212' || c == '\uFF0D';
    }
}
