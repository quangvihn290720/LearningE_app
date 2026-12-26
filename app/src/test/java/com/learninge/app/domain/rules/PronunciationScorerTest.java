package com.learninge.app.domain.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.learninge.app.domain.rules.PronunciationScorer.Grade;
import com.learninge.app.domain.rules.PronunciationScorer.Score;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class PronunciationScorerTest {

    @Test
    public void similarity_sameWordIgnoringCaseAndPunctuation_is100() {
        assertEquals(100, PronunciationScorer.similarity("Mother", "mother."));
        assertEquals(100, PronunciationScorer.similarity("How are you?", "how   are you"));
    }

    @Test
    public void similarity_keepsApostropheInsideWord() {
        assertEquals(100, PronunciationScorer.similarity("don't", "Don’t"));
    }

    @Test
    public void similarity_oneLetterOffInSixLetters_is83() {
        // "mather" khác "mother" 1 chữ: 100 × 5/6 ≈ 83.
        assertEquals(83, PronunciationScorer.similarity("mother", "mather"));
    }

    @Test
    public void similarity_completelyDifferent_isLow() {
        assertTrue(PronunciationScorer.similarity("teacher", "banana") < PronunciationScorer.GOOD_FROM);
    }

    @Test
    public void similarity_emptyHeard_is0() {
        assertEquals(0, PronunciationScorer.similarity("apple", ""));
        assertEquals(0, PronunciationScorer.similarity("", ""));
    }

    @Test
    public void similarity_japaneseCountsWholeCharacters() {
        assertEquals(100, PronunciationScorer.similarity("ありがとう", "ありがとう"));
        assertEquals(80, PronunciationScorer.similarity("ありがとう", "ありかとう"));
    }

    @Test
    public void gradeOf_usesThresholds() {
        assertEquals(Grade.EXCELLENT, PronunciationScorer.gradeOf(90));
        assertEquals(Grade.GOOD, PronunciationScorer.gradeOf(89));
        assertEquals(Grade.GOOD, PronunciationScorer.gradeOf(70));
        assertEquals(Grade.TRY_AGAIN, PronunciationScorer.gradeOf(69));
    }

    @Test
    public void best_picksHighestOption() {
        Score score = PronunciationScorer.best("brother", Arrays.asList("bother", "brother", "brothers"));
        assertEquals(100, score.percent());
        assertEquals(Grade.EXCELLENT, score.grade());
        assertEquals("brother", score.heard());
    }

    @Test
    public void best_skipsBlankOptions() {
        Score score = PronunciationScorer.best("cat", Arrays.asList(" ", null, "cut"));
        assertEquals("cut", score.heard());
        assertEquals(67, score.percent());
    }

    @Test
    public void best_nothingHeard_isTryAgainWithEmptyText() {
        Score none = PronunciationScorer.best("cat", List.of());
        assertEquals(0, none.percent());
        assertEquals(Grade.TRY_AGAIN, none.grade());
        assertEquals("", none.heard());
        assertEquals("", PronunciationScorer.best("cat", null).heard());
    }
}
