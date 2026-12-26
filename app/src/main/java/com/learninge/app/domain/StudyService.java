package com.learninge.app.domain;

import android.database.SQLException;

import com.learninge.app.core.ErrorCode;
import com.learninge.app.core.Result;
import com.learninge.app.core.SessionStore;
import com.learninge.app.data.dao.CardProgressDao;
import com.learninge.app.data.dao.QuizAttemptDao;
import com.learninge.app.data.dao.StatisticsDao;
import com.learninge.app.data.dao.UserDao;
import com.learninge.app.data.dao.WordDao;
import com.learninge.app.data.model.ActivityType;
import com.learninge.app.data.model.DeckSummary;
import com.learninge.app.data.model.QuizAnswerInput;
import com.learninge.app.data.model.QuizAttemptDetail;
import com.learninge.app.data.model.QuizAttemptSummary;
import com.learninge.app.data.model.SessionSummary;
import com.learninge.app.data.model.TodaySession;
import com.learninge.app.data.model.User;
import com.learninge.app.data.model.WordDetail;
import com.learninge.app.data.model.WordItem;
import com.learninge.app.data.model.XpGain;
import com.learninge.app.data.repo.StudyRepository;
import com.learninge.app.domain.rules.LeitnerScheduler;
import com.learninge.app.domain.rules.ReviewPriority;
import com.learninge.app.domain.rules.StreakCalculator.Streak;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phiên học thẻ: học từ mới và ôn tập.
 */
public class StudyService {
    public static final int MAX_REVIEW_CARDS = 50;
    // Lấy rộng hơn 50 để ReviewPriority còn chọn được thẻ hay quên nằm sau trong lịch.
    static final int REVIEW_CANDIDATES = 500;
    public static final long NO_DECK = -1;

    private final WordDao words;
    private final CardProgressDao cards;
    private final StudyRepository study;
    private final QuizAttemptDao quizAttempts;
    private final StatisticsDao statistics;
    private final UserDao users;
    private final DeckService decks;
    private final ProgressService progress;
    private final XpService xp;
    private final SessionStore session;
    private final Clock clock;

    public StudyService(WordDao words, CardProgressDao cards, StudyRepository study, QuizAttemptDao quizAttempts,
                        StatisticsDao statistics, UserDao users, DeckService decks, ProgressService progress,
                        XpService xp, SessionStore session, Clock clock) {
        this.words = words;
        this.cards = cards;
        this.study = study;
        this.quizAttempts = quizAttempts;
        this.statistics = statistics;
        this.users = users;
        this.decks = decks;
        this.progress = progress;
        this.xp = xp;
        this.session = session;
        this.clock = clock;
    }

    private long currentUserId() {
        long userId = session.userId();
        if (userId != SessionStore.NO_USER) {
            return userId;
        }
        User last = users.findLast();
        if (last != null) {
            session.enterGuest(last.id());
            return last.id();
        }
        return SessionStore.NO_USER;
    }

    /**
     * Các từ Mới của bộ, số lượng theo mục tiêu mỗi ngày. Gọi trên {@code dbRead}.
     */
    public Result<List<WordDetail>> newSession(long deckId) {
        try {
            long userId = currentUserId();
            Result<DeckSummary> deck = decks.getDeck(deckId);
            if (!deck.isOk()) {
                return Result.errorOf(deck);
            }
            int size = LeitnerScheduler.newSessionSize(decks.dailyGoal(),
                    cards.countLearnedOn(userId, LocalDate.now(clock).toString()), deck.value.newWords());
            return cardsOf(deckId == DeckService.FAVORITES ? words.listNewFavorites(userId, size)
                    : words.listNew(userId, deckId, size));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Từ mới của phiên hôm nay: từ mới của bộ {@code deckId}, thiếu thì lấy tiếp các chủ đề sau nó
     * ({@link DeckService#continueDecks}), đúng số Trang chủ đã báo. Gọi trên {@code dbRead}.
     */
    public Result<List<WordDetail>> todayNewWords(long deckId) {
        try {
            long userId = currentUserId();
            Result<DeckSummary> deck = decks.getDeck(deckId);
            if (!deck.isOk()) {
                return Result.errorOf(deck);
            }
            Result<List<DeckSummary>> builtin = decks.listBuiltinDecks(null, null);
            if (!builtin.isOk()) {
                return Result.errorOf(builtin);
            }
            List<DeckSummary> sources = DeckService.continueDecks(deck.value, builtin.value, decks.userLevel());
            int size = LeitnerScheduler.newSessionSize(decks.dailyGoal(),
                    cards.countLearnedOn(userId, LocalDate.now(clock).toString()), DeckService.newWordsOf(sources));
            List<WordItem> items = new ArrayList<>();
            for (DeckSummary source : sources) {
                int left = size - items.size();
                if (left <= 0) {
                    break;
                }
                long id = source.deck().id();
                items.addAll(id == DeckService.FAVORITES ? words.listNewFavorites(userId, left)
                        : words.listNew(userId, id, left));
            }
            return cardsOf(items);
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Phiên của nút "Bắt đầu học": thẻ đến hạn rồi từ mới ({@link #todayNewWords}), đúng số Trang chủ đã báo.
     * {@link #NO_DECK} thì chỉ ôn. Gọi trên {@code dbRead}.
     */
    public Result<TodaySession> todaySession(long deckId) {
        Result<List<WordDetail>> due = reviewSession();
        if (!due.isOk() && due.error != ErrorCode.NOTHING_TO_STUDY) {
            return Result.errorOf(due);
        }
        Result<List<WordDetail>> fresh = deckId == NO_DECK ? Result.error(ErrorCode.NOTHING_TO_STUDY)
                : todayNewWords(deckId);
        if (!fresh.isOk() && fresh.error != ErrorCode.NOTHING_TO_STUDY) {
            return Result.errorOf(fresh);
        }
        if (!due.isOk() && !fresh.isOk()) {
            return Result.error(ErrorCode.NOTHING_TO_STUDY);
        }
        return Result.ok(new TodaySession(due.isOk() ? due.value : List.of(), fresh.isOk() ? fresh.value : List.of()));
    }

    /**
     * Thẻ đến hạn, chọn theo {@link ReviewPriority} (hay quên, quá hạn lâu, hộp thấp trước), tối đa 50.
     * Gọi trên {@code dbRead}.
     */
    public Result<List<WordDetail>> reviewSession() {
        try {
            long userId = currentUserId();
            LocalDate today = LocalDate.now(clock);
            return cardsOf(prioritize(words.listDue(userId, today.toString(), REVIEW_CANDIDATES), today));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Ôn riêng một bộ (sổ tay, bộ tự tạo, "Yêu thích"): thẻ đến hạn của bộ; chưa có thẻ nào đến hạn thì ôn thêm mọi
     * thẻ đã học, hộp thấp trước. Tối đa 50. Gọi trên {@code dbRead}.
     */
    public Result<List<WordDetail>> deckReviewSession(long deckId) {
        try {
            long userId = currentUserId();
            String today = LocalDate.now(clock).toString();
            boolean isFavorites = deckId == DeckService.FAVORITES;
            LocalDate day = LocalDate.parse(today);
            List<WordItem> due = isFavorites ? words.listDueFavorites(userId, today, REVIEW_CANDIDATES)
                    : words.listDueInDeck(userId, deckId, today, REVIEW_CANDIDATES);
            if (!due.isEmpty()) {
                return cardsOf(prioritize(due, day));
            }
            return cardsOf(prioritize(isFavorites ? words.listLearnedFavorites(userId, REVIEW_CANDIDATES)
                    : words.listLearnedInDeck(userId, deckId, REVIEW_CANDIDATES), day));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Đánh giá trong phiên ôn riêng một bộ. Thẻ chưa đến hạn mà vẫn nhớ thì giữ nguyên lịch, để ôn thêm không đẩy
     * thẻ lên hộp cao sớm; quên thì về hộp 1 như thường. Gọi trên {@code dbWrite}.
     */
    public Result<Integer> rateExtraReview(long wordId, boolean remembered) {
        try {
            long userId = currentUserId();
            if (remembered && userId != SessionStore.NO_USER) {
                WordItem item = words.findById(userId, wordId);
                String today = LocalDate.now(clock).toString();
                if (item != null && item.box() != null && item.nextReviewDate() != null
                        && item.nextReviewDate().compareTo(today) > 0) {
                    return Result.ok(item.box());
                }
            }
            return rate(wordId, remembered);
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Số thẻ ở hộp 1..5, để so trước và sau phiên.
     */
    public List<Integer> boxCounts() {
        return statistics.countByBox(currentUserId());
    }

    public int currentStreak() {
        Result<Integer> streak = progress.currentStreak();
        return streak.isOk() ? streak.value : 0;
    }

    /**
     * Đánh giá một thẻ; lưu ngay nên thoát giữa phiên không mất. Gọi trên {@code dbWrite}.
     */
    public Result<Integer> rate(long wordId, boolean remembered) {
        try {
            long userId = currentUserId();
            if (userId == SessionStore.NO_USER) {
                return Result.error(ErrorCode.NOT_FOUND);
            }
            return Result.ok(study.rate(userId, wordId, remembered, LocalDate.now(clock), clock.millis()));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Kết thúc phiên: ghi hoạt động học và chuỗi ngày. Gọi trên {@code dbWrite}.
     */
    public Result<SessionSummary> finishSession(ActivityType kind, long deckId, int remembered, int forgotten,
                                                int streakBefore, List<Integer> boxesBefore) {
        long userId = currentUserId();
        // Bộ ảo "Yêu thích" và phiên ôn tập không gắn với bộ nào.
        Result<DeckSummary> deck = deckId < 0 ? null : decks.getDeck(deckId);
        Result<Streak> streak = progress.record(kind, deck == null || !deck.isOk() ? null : deck.value.deck().uuid());
        if (!streak.isOk()) {
            return Result.errorOf(streak);
        }
        Result<XpGain> gain = xp.recordCards(UUID.randomUUID().toString(), remembered, forgotten);
        User user = users.findById(userId);
        return Result.ok(new SessionSummary(kind, deckId, user == null ? "" : user.displayName(), remembered, forgotten,
                streakBefore, streak.value.current, gain.isOk() ? gain.value : XpGain.NONE, boxesBefore, boxCounts(),
                0));
    }

    /**
     * Kết thúc phiên "Bắt đầu học": ghi cả hoạt động ôn tập và học từ mới. Gọi trên {@code dbWrite}.
     *
     * @param reviewed số thẻ đến hạn đã ôn
     * @param learned  số từ mới đã học, 0 thì phiên chỉ là ôn tập
     */
    public Result<SessionSummary> finishTodaySession(long deckId, int reviewed, int learned, int remembered,
                                                     int forgotten, int streakBefore, List<Integer> boxesBefore) {
        if (learned == 0) {
            return finishSession(ActivityType.REVIEW, NO_DECK, remembered, forgotten, streakBefore, boxesBefore);
        }
        if (reviewed > 0) {
            Result<Streak> review = progress.record(ActivityType.REVIEW, null);
            if (!review.isOk()) {
                return Result.errorOf(review);
            }
        }
        Result<SessionSummary> summary = finishSession(ActivityType.LEARN, deckId, remembered, forgotten,
                streakBefore, boxesBefore);
        return summary.isOk() ? Result.ok(summary.value.withReviewed(reviewed)) : summary;
    }

    /**
     * Thoát giữa phiên: không tính là hoạt động học nhưng vẫn được XP của các thẻ đã đánh giá.
     */
    public void leaveSession(int remembered, int forgotten) {
        xp.recordCards(UUID.randomUUID().toString(), remembered, forgotten);
    }

    /**
     * Kết thúc bài quiz chủ đề (màn Làm quiz): ghi nhận kết quả, câu trả lời, chuỗi ngày và XP. Gọi trên dbWrite.
     */
    public Result<Long> finishQuiz(long deckId, String attemptUuid, int correctCount, int totalCount,
                                   int durationSec, List<QuizAnswerInput> answers) {
        try {
            long userId = currentUserId();
            if (userId == SessionStore.NO_USER) {
                return Result.ok(-1L);
            }
            long now = clock.millis();
            long attemptId = study.recordQuizAttempt(
                    userId, deckId, attemptUuid, correctCount, totalCount, durationSec, now, answers);
            Result<DeckSummary> deck = deckId < 0 ? null : decks.getDeck(deckId);
            String deckUuid = (deck != null && deck.isOk() && deck.value != null && deck.value.deck() != null)
                    ? deck.value.deck().uuid() : null;
            progress.record(ActivityType.QUIZ, deckUuid);
            xp.recordQuiz(attemptUuid, correctCount, totalCount);
            return Result.ok(attemptId);
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Lịch sử các lượt làm quiz của người dùng hiện tại, mới nhất trước. Gọi trên {@code dbRead}.
     */
    public Result<List<QuizAttemptSummary>> listQuizHistory() {
        try {
            long userId = currentUserId();
            if (userId == SessionStore.NO_USER) {
                return Result.ok(List.of());
            }
            return Result.ok(quizAttempts.listByUser(userId));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Chi tiết một lượt quiz gồm tóm tắt và danh sách câu trả lời sai. Gọi trên {@code dbRead}.
     */
    public Result<QuizAttemptDetail> getQuizAttempt(long attemptId) {
        try {
            long userId = currentUserId();
            if (userId == SessionStore.NO_USER) {
                return Result.error(ErrorCode.NOT_FOUND);
            }
            QuizAttemptSummary summary = quizAttempts.findById(attemptId, userId);
            if (summary == null) {
                return Result.error(ErrorCode.NOT_FOUND);
            }
            return Result.ok(new QuizAttemptDetail(summary, quizAttempts.listWrongAnswers(attemptId)));
        } catch (SQLException failed) {
            return Result.error(ErrorCode.DB, failed.getMessage());
        }
    }

    /**
     * Sắp thẻ theo {@link ReviewPriority} và giữ tối đa {@link #MAX_REVIEW_CARDS} thẻ.
     */
    static List<WordItem> prioritize(List<WordItem> items, LocalDate today) {
        List<ReviewPriority.Candidate> candidates = new ArrayList<>();
        Map<Long, WordItem> byId = new HashMap<>();
        for (WordItem item : items) {
            LocalDate next = item.nextReviewDate() == null ? null : LocalDate.parse(item.nextReviewDate());
            candidates.add(new ReviewPriority.Candidate(item.word().id(), item.box(), next, item.lapseCount()));
            byId.put(item.word().id(), item);
        }
        List<WordItem> ordered = new ArrayList<>();
        for (long id : ReviewPriority.order(candidates, today, MAX_REVIEW_CARDS)) {
            ordered.add(byId.get(id));
        }
        return ordered;
    }

    private Result<List<WordDetail>> cardsOf(List<WordItem> items) {
        List<WordDetail> result = new ArrayList<>();
        for (WordItem item : items) {
            Result<WordDetail> card = decks.getWord(item.word().id());
            if (!card.isOk()) {
                return Result.errorOf(card);
            }
            result.add(card.value);
        }
        return result.isEmpty() ? Result.error(ErrorCode.NOTHING_TO_STUDY) : Result.ok(result);
    }
}
