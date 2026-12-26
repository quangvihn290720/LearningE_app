package com.learninge.app.data.repo;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;

import com.learninge.app.data.dao.CardProgressDao;
import com.learninge.app.data.db.DatabaseHelper;
import com.learninge.app.data.db.DbContract;
import com.learninge.app.data.model.QuizAnswerInput;
import com.learninge.app.domain.rules.LeitnerScheduler;

import java.time.LocalDate;
import java.util.List;

/**
 * Ghi kết quả đánh giá thẻ.
 */
public final class StudyRepository {
    private final DatabaseHelper database;
    private final CardProgressDao cards;

    public StudyRepository(DatabaseHelper database) {
        this.database = database;
        cards = new CardProgressDao(database);
    }

    /**
     * Trả hộp mới của thẻ.
     */
    public int rate(long userId, long wordId, boolean remembered, LocalDate today, long now) {
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            Integer current = cards.findBox(userId, wordId);
            int box = LeitnerScheduler.nextBox(current, remembered);
            cards.save(userId, wordId, box, LeitnerScheduler.nextReviewDate(box, today), today, now, !remembered);
            db.setTransactionSuccessful();
            return box;
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Ghi kết quả bài quiz chủ đề (màn Làm quiz, màn Kết quả quiz) vào bảng quiz_attempts và quiz_answers.
     */
    public long recordQuizAttempt(long userId, long deckId, String attemptUuid, int correctCount, int totalCount,
                                  int durationSec, long now, List<QuizAnswerInput> answers) {
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            int score = totalCount > 0 ? (int) Math.round(correctCount * 100.0 / totalCount) : 0;
            ContentValues values = new ContentValues();
            values.put(DbContract.Sync.UUID, attemptUuid);
            values.put(DbContract.QuizAttempts.USER_ID, userId);
            values.put(DbContract.QuizAttempts.SOURCE_TYPE, "DECK");
            if (deckId > 0) {
                values.put(DbContract.QuizAttempts.DECK_ID, deckId);
            }
            values.put(DbContract.QuizAttempts.SCORE, score);
            values.put(DbContract.QuizAttempts.CORRECT_COUNT, correctCount);
            values.put(DbContract.QuizAttempts.TOTAL_COUNT, totalCount);
            values.put(DbContract.QuizAttempts.DURATION_SEC, Math.max(1, durationSec));
            values.put(DbContract.QuizAttempts.CREATED_AT, now);
            values.put(DbContract.Sync.UPDATED_AT, now);
            values.put(DbContract.Sync.DIRTY, 1);
            long attemptId = db.insert(DbContract.QuizAttempts.TABLE, null, values);
            if (attemptId > 0 && answers != null) {
                for (QuizAnswerInput answer : answers) {
                    ContentValues row = new ContentValues();
                    row.put(DbContract.QuizAnswers.ATTEMPT_ID, attemptId);
                    row.put(DbContract.QuizAnswers.QUESTION_TYPE,
                            answer.questionType() != null ? answer.questionType() : "MC_EN_VI");
                    if (answer.wordId() > 0) {
                        row.put(DbContract.QuizAnswers.WORD_ID, answer.wordId());
                    }
                    row.put(DbContract.QuizAnswers.PROMPT, answer.prompt() != null ? answer.prompt() : "");
                    row.put(DbContract.QuizAnswers.USER_ANSWER,
                            answer.userAnswer() != null ? answer.userAnswer() : "");
                    row.put(DbContract.QuizAnswers.CORRECT_ANSWER,
                            answer.correctAnswer() != null ? answer.correctAnswer() : "");
                    row.put(DbContract.QuizAnswers.IS_CORRECT, answer.isCorrect() ? 1 : 0);
                    db.insert(DbContract.QuizAnswers.TABLE, null, row);
                }
            }
            db.setTransactionSuccessful();
            return attemptId;
        } finally {
            db.endTransaction();
        }
    }
}
