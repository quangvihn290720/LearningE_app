package com.learninge.app.ui.auth;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Widget Cloudflare Turnstile trong WebView. Trang được tải với gốc {@code https://<host>/} để khớp hostname
 * đã khai báo cho widget. Chỉ WebView này bật JavaScript và DOM storage; không đọc file, không đọc content
 * provider, không điều hướng ra ngoài {@code challenges.cloudflare.com}.
 * <p>
 * Token chỉ dùng một lần và hết hạn sau 300 giây: gửi đăng ký xong (dù lỗi) thì gọi {@link #reset()} để lấy
 * token mới. Màn hình gọi {@link #destroy()} khi hủy view.
 */
public class TurnstileView extends FrameLayout {
    private static final String TAG = "TurnstileView";

    /** Gọi trên luồng giao diện. */
    public interface Listener {
        /** Có token mới. */
        void onToken(@NonNull String token);

        /** Token cũ hết hiệu lực (hết hạn, lỗi hoặc đang lấy lại). {@code isFailed}: hiện nút Thử lại. */
        void onCleared(boolean isFailed);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView webView;
    private Listener listener;
    private String siteKey;
    private String host;
    private boolean isReady;
    private boolean isFailed;

    public TurnstileView(@NonNull Context context) {
        super(context);
    }

    public TurnstileView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * Dựng widget. {@code siteKey} và {@code host} phải hợp lệ ({@link TurnstileRules#isEnabled}).
     */
    public void start(@NonNull String siteKey, @NonNull String host, @NonNull Listener listener) {
        this.siteKey = siteKey;
        this.host = host;
        this.listener = listener;
        load();
    }

    /** Bỏ token hiện có và lấy token mới. Trang chưa dựng được widget thì tải lại trang. */
    public void reset() {
        if (listener == null) {
            return;
        }
        notifyCleared(false);
        if (webView == null || !isReady) {
            load();
            return;
        }
        webView.evaluateJavascript("lgReset()", value -> {
            if (!"true".equals(value)) {
                load();
            }
        });
    }

    /** Có mạng trở lại: chỉ thử lại khi widget đang báo lỗi, không cắt ngang thử thách đang làm. */
    public void retryIfFailed() {
        if (isFailed) {
            reset();
        }
    }

    public void destroy() {
        listener = null;
        main.removeCallbacksAndMessages(null);
        if (webView != null) {
            webView.removeJavascriptInterface(TurnstileRules.BRIDGE);
            webView.stopLoading();
            removeView(webView);
            webView.destroy();
            webView = null;
        }
    }

    private void load() {
        if (listener == null) {
            // Đã hủy view (lời gọi lại của evaluateJavascript tới muộn).
            return;
        }
        isReady = false;
        isFailed = false;
        if (webView == null) {
            webView = createWebView();
            if (webView == null) {
                fail();
                return;
            }
        }
        webView.loadDataWithBaseURL(TurnstileRules.baseUrl(host), TurnstileRules.html(siteKey), "text/html",
                "utf-8", null);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Nullable
    private WebView createWebView() {
        WebView view;
        try {
            view = new WebView(getContext());
        } catch (RuntimeException e) {
            // Gói WebView đang cập nhật hoặc bị tắt.
            Log.w(TAG, "Không tạo được WebView", e);
            return null;
        }
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setVerticalScrollBarEnabled(false);
        view.setHorizontalScrollBarEnabled(false);
        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView webView, WebResourceRequest request) {
                // true = chặn. Không mở trình duyệt ngoài.
                return !TurnstileRules.isAllowedNavigation(request.getUrl().toString(), request.isForMainFrame());
            }
        });
        view.addJavascriptInterface(new Bridge(), TurnstileRules.BRIDGE);
        addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return view;
    }

    private void fail() {
        isFailed = true;
        notifyCleared(true);
    }

    private void notifyCleared(boolean failed) {
        if (listener != null) {
            listener.onCleared(failed);
        }
    }

    /** Trang gọi trên luồng của WebView, chuyển sang luồng giao diện. */
    private final class Bridge {
        @JavascriptInterface
        public void onReady() {
            main.post(() -> isReady = true);
        }

        @JavascriptInterface
        public void onToken(String token) {
            main.post(() -> {
                if (listener == null) {
                    return;
                }
                if (TurnstileRules.isToken(token)) {
                    isFailed = false;
                    listener.onToken(token);
                } else {
                    fail();
                }
            });
        }

        @JavascriptInterface
        public void onExpired() {
            // Widget tự làm mới token (refresh-expired mặc định là auto); vẫn cho bấm Thử lại.
            main.post(TurnstileView.this::fail);
        }

        @JavascriptInterface
        public void onError(String code) {
            main.post(() -> {
                String shown = code == null ? "" : code;
                Log.w(TAG, "Turnstile lỗi " + shown.substring(0, Math.min(shown.length(), 32)));
                fail();
            });
        }
    }
}
