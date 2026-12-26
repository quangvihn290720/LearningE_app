package com.learninge.app.domain.rules;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Chấm phát âm: so chữ mà bộ nhận dạng giọng nói nghe được với từ cần đọc. Java thuần.
 *
 * <p>Điểm = 100 × (1 − khoảng cách Levenshtein / độ dài chuỗi dài hơn), tính trên chữ đã chuẩn hóa (chữ thường, bỏ
 * dấu câu, gộp khoảng trắng). Bộ nhận dạng trả nhiều phương án, lấy phương án điểm cao nhất.
 */
public final class PronunciationScorer {
    public static final int EXCELLENT_FROM = 90;
    public static final int GOOD_FROM = 70;

    // Giữ chữ, số và dấu nháy trong từ (don't, it's); bỏ mọi dấu câu khác.
    private static final Pattern PUNCTUATION = Pattern.compile("[^\\p{L}\\p{N}\\p{M}'\\s]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    public enum Grade {
        EXCELLENT, GOOD, TRY_AGAIN
    }

    /**
     * {@code heard} là phương án được chọn, rỗng nếu không nghe được gì.
     */
    public record Score(int percent, Grade grade, String heard) {
    }

    private PronunciationScorer() {
    }

    public static Score best(String target, List<String> heardOptions) {
        Score best = new Score(0, Grade.TRY_AGAIN, "");
        if (heardOptions == null) {
            return best;
        }
        for (String heard : heardOptions) {
            if (heard == null || heard.isBlank()) {
                continue;
            }
            int percent = similarity(target, heard);
            if (percent > best.percent() || best.heard().isEmpty()) {
                best = new Score(percent, gradeOf(percent), heard.strip());
            }
        }
        return best;
    }

    public static Grade gradeOf(int percent) {
        if (percent >= EXCELLENT_FROM) {
            return Grade.EXCELLENT;
        }
        return percent >= GOOD_FROM ? Grade.GOOD : Grade.TRY_AGAIN;
    }

    /**
     * 0..100. Hai chuỗi rỗng sau chuẩn hóa thì 0, vì không có gì để chấm.
     */
    public static int similarity(String target, String heard) {
        String a = normalize(target);
        String b = normalize(heard);
        int longest = Math.max(a.codePointCount(0, a.length()), b.codePointCount(0, b.length()));
        if (longest == 0) {
            return 0;
        }
        return (int) Math.round(100.0 * (longest - distance(a, b)) / longest);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String folded = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('’', '\'');
        String noPunctuation = PUNCTUATION.matcher(folded).replaceAll(" ");
        return SPACES.matcher(noPunctuation).replaceAll(" ").strip();
    }

    // Levenshtein theo code point để chữ Nhật/Trung/Hàn không bị tách đôi.
    static int distance(String a, String b) {
        int[] x = a.codePoints().toArray();
        int[] y = b.codePoints().toArray();
        int[] previous = new int[y.length + 1];
        int[] current = new int[y.length + 1];
        for (int j = 0; j <= y.length; j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= x.length; i++) {
            current[0] = i;
            for (int j = 1; j <= y.length; j++) {
                int cost = x[i - 1] == y[j - 1] ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[y.length];
    }
}
