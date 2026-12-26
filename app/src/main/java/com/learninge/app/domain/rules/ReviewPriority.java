package com.learninge.app.domain.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Chọn thẻ cho phiên ôn: thẻ hay quên, quá hạn lâu, ở hộp thấp được ôn trước. Java thuần.
 *
 * <p>Điểm ưu tiên = 3 × số lần quên (tối đa 10 lần) + số ngày quá hạn (tối đa 14) + 2 × (5 − hộp).
 * Điểm bằng nhau thì ngày ôn sớm hơn trước, rồi mã từ nhỏ hơn trước, để kết quả luôn giống nhau.
 */
public final class ReviewPriority {
    public static final int LAPSE_WEIGHT = 3;
    public static final int MAX_COUNTED_LAPSES = 10;
    public static final int MAX_COUNTED_OVERDUE_DAYS = 14;
    public static final int BOX_WEIGHT = 2;

    /**
     * Một thẻ ứng viên. {@code box} null (thẻ Mới) được coi như hộp 1.
     */
    public record Candidate(long wordId, Integer box, LocalDate nextReview, int lapses) {
    }

    private ReviewPriority() {
    }

    public static int score(int lapses, long overdueDays, int box) {
        int counted = Math.min(Math.max(lapses, 0), MAX_COUNTED_LAPSES);
        long overdue = Math.min(Math.max(overdueDays, 0), MAX_COUNTED_OVERDUE_DAYS);
        int clampedBox = Math.min(Math.max(box, LeitnerScheduler.MIN_BOX), LeitnerScheduler.MAX_BOX);
        return LAPSE_WEIGHT * counted + (int) overdue + BOX_WEIGHT * (LeitnerScheduler.MAX_BOX - clampedBox);
    }

    public static int score(Candidate card, LocalDate today) {
        long overdue = card.nextReview() == null ? 0 : ChronoUnit.DAYS.between(card.nextReview(), today);
        return score(card.lapses(), overdue, card.box() == null ? LeitnerScheduler.MIN_BOX : card.box());
    }

    /**
     * Mã từ theo thứ tự nên ôn, tối đa {@code limit} thẻ.
     */
    public static List<Long> order(List<Candidate> cards, LocalDate today, int limit) {
        List<Candidate> sorted = new ArrayList<>(cards);
        sorted.sort(Comparator.<Candidate>comparingInt(card -> score(card, today)).reversed()
                .thenComparing(Candidate::nextReview, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingLong(Candidate::wordId));
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < Math.min(Math.max(limit, 0), sorted.size()); i++) {
            ids.add(sorted.get(i).wordId());
        }
        return ids;
    }
}
