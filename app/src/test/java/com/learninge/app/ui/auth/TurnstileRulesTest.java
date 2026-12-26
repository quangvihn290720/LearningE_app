package com.learninge.app.ui.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TurnstileRulesTest {

    @Test
    public void isSiteKey_onlyLettersDigitsUnderscoreDash() {
        assertTrue(TurnstileRules.isSiteKey("0x4AAAAAAABkMYinukE8nzY"));
        assertTrue(TurnstileRules.isSiteKey("1x00000000000000000000AA"));
        assertTrue(TurnstileRules.isSiteKey("a_b-c"));
        assertFalse(TurnstileRules.isSiteKey(null));
        assertFalse(TurnstileRules.isSiteKey(""));
        assertFalse(TurnstileRules.isSiteKey("abc'});alert(1);//"));
        assertFalse(TurnstileRules.isSiteKey("abc def"));
        assertFalse(TurnstileRules.isSiteKey("abc</script>"));
        assertFalse(TurnstileRules.isSiteKey("x".repeat(101)));
    }

    @Test
    public void isHost_bareHostnameOnly() {
        assertTrue(TurnstileRules.isHost("learninge.example.com"));
        assertTrue(TurnstileRules.isHost("LearningE.Example.com"));
        assertTrue(TurnstileRules.isHost("app-1.example.vn"));
        assertFalse(TurnstileRules.isHost(null));
        assertFalse(TurnstileRules.isHost(""));
        assertFalse(TurnstileRules.isHost("https://learninge.example.com"));
        assertFalse(TurnstileRules.isHost("learninge.example.com/"));
        assertFalse(TurnstileRules.isHost("learninge.example.com:443"));
        assertFalse(TurnstileRules.isHost("evil.com#.example.com"));
        assertFalse(TurnstileRules.isHost("-bad.example.com"));
        assertFalse(TurnstileRules.isHost("a..b"));
        assertFalse(TurnstileRules.isHost("example.com."));
    }

    @Test
    public void isEnabled_needsSiteKeyAndHost() {
        assertTrue(TurnstileRules.isEnabled("0x4AAA", "learninge.example.com"));
        assertFalse(TurnstileRules.isEnabled("", "learninge.example.com"));
        assertFalse(TurnstileRules.isEnabled("0x4AAA", ""));
        assertFalse(TurnstileRules.isEnabled("", ""));
    }

    @Test
    public void canSubmit_waitsForTokenOnlyWhenEnabled() {
        assertTrue(TurnstileRules.canSubmit(false, null));
        assertTrue(TurnstileRules.canSubmit(false, ""));
        assertFalse(TurnstileRules.canSubmit(true, null));
        assertFalse(TurnstileRules.canSubmit(true, ""));
        assertTrue(TurnstileRules.canSubmit(true, "0.abc_DEF-123.xyz"));
    }

    @Test
    public void isToken_printableAsciiUpTo2048() {
        assertTrue(TurnstileRules.isToken("0.abc_DEF-123.xyz"));
        assertTrue(TurnstileRules.isToken("x".repeat(2048)));
        assertFalse(TurnstileRules.isToken("x".repeat(2049)));
        assertFalse(TurnstileRules.isToken("abc def"));
        assertFalse(TurnstileRules.isToken("abc\n"));
        assertFalse(TurnstileRules.isToken("tôken"));
    }

    @Test
    public void tokenToSend_emptyWhenDisabledOrMissing() {
        assertEquals("", TurnstileRules.tokenToSend(false, "0.abc"));
        assertEquals("", TurnstileRules.tokenToSend(true, null));
        assertEquals("", TurnstileRules.tokenToSend(true, "bad token"));
        assertEquals("0.abc", TurnstileRules.tokenToSend(true, "0.abc"));
    }

    @Test
    public void isAllowedNavigation_onlyChallengeHostOverHttps() {
        assertTrue(TurnstileRules.isAllowedNavigation(
                "https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/turnstile/if/ov2/av0", false));
        assertTrue(TurnstileRules.isAllowedNavigation("https://challenges.cloudflare.com/turnstile/v0/api.js", true));
        assertTrue(TurnstileRules.isAllowedNavigation("about:blank", false));
        assertFalse(TurnstileRules.isAllowedNavigation("about:blank", true));
        assertFalse(TurnstileRules.isAllowedNavigation("http://challenges.cloudflare.com/", false));
        assertFalse(TurnstileRules.isAllowedNavigation("https://www.cloudflare.com/privacypolicy/", true));
        assertFalse(TurnstileRules.isAllowedNavigation("https://challenges.cloudflare.com.evil.com/", false));
        assertFalse(TurnstileRules.isAllowedNavigation("https://evil.com@challenges.cloudflare.com/", false));
        assertFalse(TurnstileRules.isAllowedNavigation("https://challenges.cloudflare.com:8443/", false));
        assertFalse(TurnstileRules.isAllowedNavigation("intent://scan#Intent;end", true));
        assertFalse(TurnstileRules.isAllowedNavigation("javascript:alert(1)", false));
        assertFalse(TurnstileRules.isAllowedNavigation("file:///etc/hosts", false));
        assertFalse(TurnstileRules.isAllowedNavigation("not a url", false));
        assertFalse(TurnstileRules.isAllowedNavigation(null, false));
    }

    @Test
    public void baseUrl_isHttpsOriginOfHost() {
        assertEquals("https://learninge.example.com/", TurnstileRules.baseUrl("LearningE.example.com"));
        assertThrows(IllegalArgumentException.class, () -> TurnstileRules.baseUrl("https://x.com"));
    }

    @Test
    public void html_insertsSiteKeyAndLoadsExplicitApi() {
        String html = TurnstileRules.html("0x4AAA_b-1");
        assertTrue(html.contains("sitekey:'0x4AAA_b-1'"));
        assertTrue(html.contains("https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit"));
        assertTrue(html.contains("turnstile.render('#w'"));
        assertTrue(html.contains("'expired-callback'"));
        assertTrue(html.contains("'error-callback'"));
        assertTrue(html.contains("theme:'auto'"));
        assertTrue(html.contains("size:'flexible'"));
        assertTrue(html.contains(TurnstileRules.BRIDGE + ".onToken("));
        assertTrue(html.contains("function lgReset()"));
    }

    @Test
    public void html_rejectsSiteKeyThatCouldBreakOutOfScript() {
        assertThrows(IllegalArgumentException.class, () -> TurnstileRules.html("a'});alert(1);({'"));
        assertThrows(IllegalArgumentException.class, () -> TurnstileRules.html("</script><script>x()"));
        assertThrows(IllegalArgumentException.class, () -> TurnstileRules.html(""));
        assertThrows(IllegalArgumentException.class, () -> TurnstileRules.html(null));
    }
}
