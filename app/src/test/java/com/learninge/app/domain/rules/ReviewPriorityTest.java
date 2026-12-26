package com.learninge.app.domain.rules;

import static org.junit.Assert.assertEquals;

import com.learninge.app.domain.rules.ReviewPriority.Candidate;

import org.junit.Test;

import java.time.LocalDate;
import java.util.List;

public class ReviewPriorityTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 26);

    @Test
    public void score_addsLapsesOverdueAndLowBox() {
        // 3×2 lần quên + 4 ngày quá hạn + 2×(5−2).
        assertEquals(16, ReviewPriority.score(2, 4, 2));
    }

    @Test
    public void score_capsLapsesAndOverdue() {
        assertEquals(3 * 10 + 14, ReviewPriority.score(50, 400, 5));
    }

    @Test
    public void score_negativeValuesCountAsZero() {
        assertEquals(0, ReviewPriority.score(-1, -3, 5));
    }

    @Test
    public void order_oftenForgottenWordComesFirst() {
        Candidate easy = new Candidate(1, 3, TODAY.minusDays(2), 0);
        Candidate hard = new Candidate(2, 3, TODAY, 4);
        assertEquals(List.of(2L, 1L), ReviewPriority.order(List.of(easy, hard), TODAY, 10));
    }

    @Test
    public void order_noLapses_fallsBackToLeitnerOrder() {
        // Không ai quên: ngày ôn sớm (quá hạn lâu) trước, rồi hộp thấp trước, giống thứ tự cũ.
        Candidate late = new Candidate(1, 2, TODAY.minusDays(3), 0);
        Candidate lowBox = new Candidate(2, 1, TODAY, 0);
        Candidate highBox = new Candidate(3, 4, TODAY, 0);
        assertEquals(List.of(1L, 2L, 3L), ReviewPriority.order(List.of(highBox, lowBox, late), TODAY, 10));
    }

    @Test
    public void order_tiesBrokenByDateThenId() {
        Candidate b = new Candidate(9, 2, TODAY, 1);
        Candidate a = new Candidate(4, 2, TODAY, 1);
        assertEquals(List.of(4L, 9L), ReviewPriority.order(List.of(b, a), TODAY, 10));
    }

    @Test
    public void order_respectsLimit() {
        List<Candidate> cards = List.of(new Candidate(1, 1, TODAY, 0), new Candidate(2, 1, TODAY, 5),
                new Candidate(3, 1, TODAY, 2));
        assertEquals(List.of(2L, 3L), ReviewPriority.order(cards, TODAY, 2));
        assertEquals(List.of(), ReviewPriority.order(cards, TODAY, 0));
    }

    @Test
    public void order_newCardCountsAsBox1() {
        Candidate fresh = new Candidate(1, null, null, 0);
        Candidate box5 = new Candidate(2, 5, TODAY, 0);
        assertEquals(List.of(1L, 2L), ReviewPriority.order(List.of(box5, fresh), TODAY, 10));
    }
}
