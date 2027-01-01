package com.crowleysimon.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlRulesTest {
    @Test
    fun isLikelyUrl_acceptsExplicitSchemes() {
        assertTrue(UrlRules.isLikelyUrl("https://example.com"))
        assertTrue(UrlRules.isLikelyUrl("https://example.com/path?q=1"))
    }

    @Test
    fun isLikelyUrl_acceptsHttpAndOtherExplicitSchemes() {
        assertTrue(UrlRules.isLikelyUrl("http://example.com"))
        assertTrue(UrlRules.isLikelyUrl("ftp://example.com/file"))
    }

    @Test
    fun isLikelyUrl_acceptsBareDomains() {
        assertTrue(UrlRules.isLikelyUrl("example.com"))
        assertTrue(UrlRules.isLikelyUrl("example.com/path"))
        assertTrue(UrlRules.isLikelyUrl("sub.example.co.uk:8080"))
        assertTrue(UrlRules.isLikelyUrl("localhost"))
    }

    @Test
    fun isLikelyUrl_rejectsSearchText() {
        assertFalse(UrlRules.isLikelyUrl("cat videos"))
        assertFalse(UrlRules.isLikelyUrl("1.5"))
        assertFalse(UrlRules.isLikelyUrl(""))
        assertFalse(UrlRules.isLikelyUrl("  "))
    }

    @Test
    fun isLikelyUrl_acceptsIpv4HostsAndNormalizesThem() {
        assertTrue(UrlRules.isLikelyUrl("192.168.1.1"))
        assertTrue(UrlRules.isLikelyUrl("192.168.1.1:8080/admin"))
        assertEquals("https://192.168.1.1", UrlRules.normalize("192.168.1.1"))
        assertEquals(
            "https://192.168.1.1:8080/admin",
            UrlRules.normalize("192.168.1.1:8080/admin"),
        )
        // Version numbers and invalid octets remain searches.
        assertFalse(UrlRules.isLikelyUrl("1.5"))
        assertFalse(UrlRules.isLikelyUrl("999.1.1.1"))
    }

    @Test
    fun normalize_prefixesHttpsToBareDomains() {
        assertEquals("https://example.com", UrlRules.normalize("example.com"))
        assertEquals("https://example.com/path", UrlRules.normalize("example.com/path"))
    }

    @Test
    fun normalize_trimsAndLowercasesHost() {
        assertEquals("https://example.com", UrlRules.normalize("  EXAMPLE.COM "))
        assertEquals("https://example.com/Path", UrlRules.normalize("EXAMPLE.com/Path"))
        assertEquals("https://example.com", UrlRules.normalize("HTTPS://Example.com"))
    }

    @Test
    fun normalize_keepsTypedHttpsScheme() {
        assertEquals("https://example.com", UrlRules.normalize("https://example.com"))
    }

    @Test
    fun normalize_keepsTypedHttpScheme() {
        assertEquals("http://example.com", UrlRules.normalize("http://example.com"))
        assertEquals("http://example.com/Path", UrlRules.normalize("HTTP://Example.com/Path"))
    }

    @Test
    fun normalize_returnsNullForBlank() {
        assertNull(UrlRules.normalize(""))
        assertNull(UrlRules.normalize("   "))
    }

    @Test
    fun emptyWebAuthority_matchesOnlyMissingAuthority() {
        listOf(
            "https://",
            "http://",
            "  HTTPS://  ",
            "https:///path",
            "HTTP://?query",
            "Https://#fragment",
        ).forEach {
            assertTrue(it, UrlRules.isWebUrlWithEmptyAuthority(it))
        }
        listOf(
            "",
            "   ",
            "https://example.com",
            "https://example.com/path?q=1",
            "http://example.org/?a",
            "https://example.com:8443/",
            "example.com",
            "localhost:8080",
            "192.168.1.1",
            "ftp://",
            "feed://example.com",
            "httpx://",
            "https:example.com",
            "https:// example.com",
        ).forEach {
            assertFalse(it, UrlRules.isWebUrlWithEmptyAuthority(it))
        }
    }

    @Test
    fun malformedHttps_leavesExistingIntentNormalizationHostAndSecurityRulesUnchanged() {
        assertTrue(UrlRules.isLikelyUrl("https://"))
        assertEquals("https://", UrlRules.normalize("https://"))
        assertNull(UrlRules.hostOf("https://"))
        assertFalse(UrlRules.requiresHttpsRefusal("https://"))
        assertTrue(UrlRules.requiresHttpsRefusal("http://example.com"))
        assertEquals("https://example.com/path?q=1", UrlRules.normalize("https://example.com/path?q=1"))
        assertEquals("example.com", UrlRules.hostOf("https://example.com/path?q=1"))
    }

    @Test
    fun hostOf_extractsLowercaseHost() {
        assertEquals("example.com", UrlRules.hostOf("https://Example.com/path"))
        assertEquals("sub.example.co.uk", UrlRules.hostOf("https://sub.example.co.uk:8080/a"))
    }

    @Test
    fun hostOf_returnsNullForMalformed() {
        assertNull(UrlRules.hostOf("not a url"))
    }

    @Test
    fun requiresHttpsRefusal_rejectsNonHttps() {
        assertTrue(UrlRules.requiresHttpsRefusal("http://example.com"))
        assertTrue(UrlRules.requiresHttpsRefusal("ftp://example.com/file"))
        assertFalse(UrlRules.requiresHttpsRefusal("https://example.com"))
    }
}
