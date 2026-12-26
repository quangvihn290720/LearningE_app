package com.learninge.app.ui.auth;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Quy tắc cho widget Cloudflare Turnstile ở màn Đăng ký: kiểm site key và tên miền, dựng trang HTML, lọc điều
 * hướng trong WebView, chặn nút Đăng ký khi chưa có token. Không dùng API Android để chạy được test JVM.
 */
final class TurnstileRules {
    /** Tên đối tượng cầu nối Java mà trang gọi tới. */
    static final String BRIDGE = "TurnstileBridge";
    /** Máy chủ duy nhất WebView được tải trang con. */
    static final String CHALLENGE_HOST = "challenges.cloudflare.com";
    /** Token tối đa 2048 ký tự theo tài liệu Turnstile. */
    static final int MAX_TOKEN_LENGTH = 2048;

    private static final Pattern SITE_KEY = Pattern.compile("[A-Za-z0-9_-]{1,100}");
    private static final Pattern HOST_LABEL = Pattern.compile("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?");

    private TurnstileRules() {
    }

    /** Site key chỉ gồm chữ, số, "_" và "-": chèn thẳng vào HTML mà không cần thoát ký tự. */
    static boolean isSiteKey(String siteKey) {
        return siteKey != null && SITE_KEY.matcher(siteKey).matches();
    }

    /**
     * Tên miền trần như {@code learninge.example.com}, không có "https://", cổng hay đường dẫn. Trang được tải
     * với gốc {@code https://<host>/} nên tên miền phải có trong danh sách hostname của widget.
     */
    static boolean isHost(String host) {
        if (host == null || host.isEmpty() || host.length() > 253) {
            return false;
        }
        for (String label : host.toLowerCase(Locale.ROOT).split("\\.", -1)) {
            if (!HOST_LABEL.matcher(label).matches()) {
                return false;
            }
        }
        return true;
    }

    /** Bật Turnstile khi bản build có cả site key và tên miền hợp lệ. Thiếu một trong hai thì đăng ký như cũ. */
    static boolean isEnabled(String siteKey, String host) {
        return isSiteKey(siteKey) && isHost(host);
    }

    /** Token Turnstile trả về: 1..2048 ký tự ASCII in được, không có khoảng trắng. */
    static boolean isToken(String token) {
        if (token == null || token.isEmpty() || token.length() > MAX_TOKEN_LENGTH) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c < 0x21 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /** Bật Turnstile thì phải có token mới được bấm Đăng ký. */
    static boolean canSubmit(boolean isEnabled, String token) {
        return !isEnabled || isToken(token);
    }

    /** Giá trị gửi trong {@code turnstile_token}: rỗng khi tắt Turnstile hoặc chưa có token. */
    static String tokenToSend(boolean isEnabled, String token) {
        return isEnabled && isToken(token) ? token : "";
    }

    /**
     * Chỉ cho tải trang của {@code challenges.cloudflare.com} qua https. Khung con được thêm about:blank và
     * about:srcdoc. Mọi địa chỉ khác (kể cả liên kết Điều khoản, Quyền riêng tư) đều bị chặn, không mở ra ngoài.
     */
    static boolean isAllowedNavigation(String url, boolean isMainFrame) {
        if (url == null) {
            return false;
        }
        if (!isMainFrame && ("about:blank".equals(url) || "about:srcdoc".equals(url))) {
            return true;
        }
        try {
            URI uri = new URI(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getRawUserInfo() == null
                    && CHALLENGE_HOST.equalsIgnoreCase(uri.getHost()) && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** Gốc trang để Turnstile thấy đúng hostname đã khai báo. */
    static String baseUrl(String host) {
        if (!isHost(host)) {
            throw new IllegalArgumentException("host");
        }
        return "https://" + host.toLowerCase(Locale.ROOT) + "/";
    }

    /**
     * Trang HTML dựng widget. Trang gọi {@link #BRIDGE}: onReady(), onToken(token), onExpired(), onError(mã).
     * {@code lgReset()} trả true khi đã reset được widget, false khi cần tải lại trang.
     *
     * @throws IllegalArgumentException site key có ký tự ngoài [A-Za-z0-9_-]
     */
    static String html(String siteKey) {
        if (!isSiteKey(siteKey)) {
            throw new IllegalArgumentException("siteKey");
        }
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<meta name=\"color-scheme\" content=\"light dark\">"
                + "<style>html,body{margin:0;padding:0;background:transparent;overflow:hidden}</style>"
                + "<script src=\"https://" + CHALLENGE_HOST + "/turnstile/v0/api.js?render=explicit\"></script>"
                + "</head><body><div id=\"w\"></div><script>"
                + "var lgWidget=null;"
                + "function lgReset(){if(window.turnstile&&lgWidget!==null){turnstile.reset(lgWidget);return true;}"
                + "return false;}"
                + "try{lgWidget=turnstile.render('#w',{sitekey:'" + siteKey + "',"
                + "callback:function(t){" + BRIDGE + ".onToken(String(t));},"
                + "'expired-callback':function(){" + BRIDGE + ".onExpired();},"
                + "'error-callback':function(c){" + BRIDGE + ".onError(String(c));return true;},"
                + "'unsupported-callback':function(){" + BRIDGE + ".onError('unsupported');},"
                + "theme:'auto',size:'flexible','response-field':false});"
                + BRIDGE + ".onReady();"
                + "}catch(e){" + BRIDGE + ".onError('load');}"
                + "</script></body></html>";
    }
}
