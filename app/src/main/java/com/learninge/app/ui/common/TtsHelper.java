package com.learninge.app.ui.common;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import java.util.Locale;

/**
 * Đọc từ bằng giọng của máy. Gắn vào vòng đời màn hình để tự tắt khi rời đi.
 */
public final class TtsHelper implements DefaultLifecycleObserver {

    /**
     * Gọi khi máy thiếu giọng đọc của ngôn ngữ.
     */
    public interface OnUnavailable {
        void onUnavailable();
    }

    /**
     * Tốc độ đọc bình thường và đọc chậm cho người mới nghe.
     */
    public static final float NORMAL_RATE = 1.0f;
    public static final float SLOW_RATE = 0.6f;

    private final Context context;
    private TextToSpeech engine;
    private boolean isReady;
    private Runnable pending;

    public TtsHelper(Context context, LifecycleOwner owner) {
        this.context = context.getApplicationContext();
        owner.getLifecycle().addObserver(this);
    }

    public void speak(String text, String localeTag, OnUnavailable onUnavailable) {
        speak(text, localeTag, NORMAL_RATE, onUnavailable);
    }

    public void speak(String text, String localeTag, float rate, OnUnavailable onUnavailable) {
        Runnable action = () -> speakNow(text, Locale.forLanguageTag(localeTag), rate, onUnavailable);
        if (isReady) {
            action.run();
            return;
        }
        pending = action;
        if (engine == null) {
            engine = new TextToSpeech(context, status -> {
                isReady = status == TextToSpeech.SUCCESS;
                if (!isReady) {
                    onUnavailable.onUnavailable();
                } else if (pending != null) {
                    pending.run();
                }
                pending = null;
            });
        }
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        pending = null;
        if (engine != null) {
            engine.shutdown();
            engine = null;
        }
        isReady = false;
    }

    private void speakNow(String text, Locale locale, float rate, OnUnavailable onUnavailable) {
        int support = engine == null ? TextToSpeech.LANG_NOT_SUPPORTED : engine.setLanguage(locale);
        if (support == TextToSpeech.LANG_MISSING_DATA || support == TextToSpeech.LANG_NOT_SUPPORTED) {
            onUnavailable.onUnavailable();
        } else {
            // Tốc độ là của cả engine, nên đặt lại mỗi lần đọc.
            engine.setSpeechRate(rate);
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, text);
        }
    }
}
