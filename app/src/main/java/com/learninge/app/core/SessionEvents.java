package com.learninge.app.core;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/**
 * Báo cho giao diện biết máy chủ đã kết thúc phiên, hoặc đòi xác thực email. Giá trị null = không có gì chờ xử lý.
 */
public final class SessionEvents {
    private final MutableLiveData<ErrorCode> ended = new MutableLiveData<>();
    private final MutableLiveData<Boolean> unverified = new MutableLiveData<>();

    public LiveData<ErrorCode> ended() {
        return ended;
    }

    public void publish(ErrorCode reason) {
        ended.postValue(reason);
    }

    /**
     * Gọi trên luồng giao diện sau khi đã chuyển màn hình, để không báo lại.
     */
    public void consume() {
        ended.setValue(null);
    }

    /**
     * Máy chủ trả EMAIL_NOT_VERIFIED: giao diện chuyển sang màn nhập mã, phiên vẫn giữ.
     */
    public LiveData<Boolean> unverified() {
        return unverified;
    }

    public void publishUnverified() {
        unverified.postValue(Boolean.TRUE);
    }

    /**
     * Gọi trên luồng giao diện sau khi đã chuyển sang màn xác thực, để không báo lại.
     */
    public void consumeUnverified() {
        unverified.setValue(null);
    }
}
