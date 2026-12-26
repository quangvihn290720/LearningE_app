package com.learninge.app.ui.common;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.learninge.app.R;
import com.learninge.app.data.model.Language;
import com.learninge.app.domain.rules.PronunciationScorer;
import com.learninge.app.domain.rules.PronunciationScorer.Score;

import java.util.ArrayList;
import java.util.List;

/**
 * Nút micro: mở trình nhận dạng giọng nói của máy (không cần quyền ghi âm vì máy tự xin), rồi chấm điểm bằng
 * {@link PronunciationScorer}. Tạo trong {@code onCreate} của Fragment vì phải đăng ký trước khi màn hình chạy.
 */
public final class PronunciationPractice {
    private static final String TAG = "Pronunciation";
    private static final int MAX_OPTIONS = 5;

    private final Fragment fragment;
    private final ActivityResultLauncher<Intent> launcher;
    private String target = "";
    private Language language;
    private View anchor;

    public PronunciationPractice(Fragment fragment) {
        this.fragment = fragment;
        launcher = fragment.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                        return;
                    }
                    ArrayList<String> heard =
                            result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    showScore(heard == null ? List.of() : heard);
                });
    }

    public void bind(View button, String text, Language wordLanguage) {
        button.setOnClickListener(v -> start(v, text, wordLanguage));
    }

    private void start(View button, String text, Language wordLanguage) {
        target = text;
        language = wordLanguage;
        anchor = button;
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, wordLanguage.ttsLocale())
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_OPTIONS)
                .putExtra(RecognizerIntent.EXTRA_PROMPT,
                        button.getResources().getString(R.string.pronounce_prompt, text));
        try {
            launcher.launch(intent);
        } catch (ActivityNotFoundException noRecognizer) {
            Snackbar.make(button, R.string.pronounce_unavailable, Snackbar.LENGTH_LONG).show();
        }
    }

    private void showScore(List<String> heard) {
        if (!fragment.isAdded() || anchor == null) {
            return;
        }
        Score score = PronunciationScorer.best(target, heard);
        Log.d(TAG, "target=" + target + " heard=" + heard + " score=" + score.percent());
        String message = score.heard().isEmpty()
                ? fragment.getString(R.string.pronounce_nothing_heard)
                : fragment.getString(R.string.pronounce_result, score.percent(), score.heard());
        View button = anchor;
        String text = target;
        Language wordLanguage = language;
        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(titleOf(score.grade()))
                .setMessage(message)
                .setNegativeButton(R.string.common_close, null)
                .setPositiveButton(R.string.pronounce_again, (dialog, which) -> start(button, text, wordLanguage))
                .show();
    }

    private static int titleOf(PronunciationScorer.Grade grade) {
        switch (grade) {
            case EXCELLENT:
                return R.string.pronounce_excellent;
            case GOOD:
                return R.string.pronounce_good;
            default:
                return R.string.pronounce_try_again;
        }
    }
}
