package com.learninge.app.domain.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VerificationCodeRulesTest {

    @Test
    public void normalize_stripsSpacesAndDashes() {
        assertEquals("123456", VerificationCodeRules.normalize(" 123 456 "));
        assertEquals("123456", VerificationCodeRules.normalize("123-456"));
        assertEquals("123456", VerificationCodeRules.normalize("12\u201334\u00A056\n"));
        assertEquals("123456", VerificationCodeRules.normalize("123\uFF0D456"));
    }

    @Test
    public void normalize_fullWidthDigits_becomeAscii() {
        assertEquals("123456", VerificationCodeRules.normalize("\uFF11\uFF12\uFF13\uFF14\uFF15\uFF16"));
        assertEquals("098765", VerificationCodeRules.normalize("\uFF10 9 8 \uFF17 6 5"));
    }

    @Test
    public void normalize_keepsOtherCharacters_soTheyFailValidation() {
        assertEquals("12a456", VerificationCodeRules.normalize("12a456"));
        assertFalse(VerificationCodeRules.isValid(VerificationCodeRules.normalize("12a456")));
        assertEquals("", VerificationCodeRules.normalize(null));
    }

    @Test
    public void isValid_exactlySixAsciiDigits() {
        assertTrue(VerificationCodeRules.isValid("000000"));
        assertTrue(VerificationCodeRules.isValid("987654"));
        for (String bad : new String[]{null, "", "12345", "1234567", "12 456", "١٢٣٤٥٦", "\uFF11\uFF12\uFF13\uFF14\uFF15\uFF16",
                "12345a"}) {
            assertFalse(String.valueOf(bad), VerificationCodeRules.isValid(bad));
        }
    }

    @Test
    public void normalizedPaste_isValid() {
        assertTrue(VerificationCodeRules.isValid(VerificationCodeRules.normalize("Mã: 123 456".substring(4))));
        assertFalse(VerificationCodeRules.isValid(VerificationCodeRules.normalize("123 45")));
    }
}
