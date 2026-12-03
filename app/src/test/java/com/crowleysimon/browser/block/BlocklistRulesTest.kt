package com.crowleysimon.browser.block

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistRulesTest {
    @Test
    fun parse_ignoresCommentsBlanksAndCase_dedupes() {
        val hosts = BlocklistRules.parse(
            """
            # comment line
            ads.example.com

            Ads.Example.com
            tracker.io
            """.trimIndent(),
        )
        assertEquals(setOf("ads.example.com", "tracker.io"), hosts)
    }

    @Test
    fun parse_toleratesHostsFileFormat() {
        val hosts = BlocklistRules.parse(
            """
            127.0.0.1 ads.example.com
            # comment
            tracker.io
            """.trimIndent(),
        )
        assertEquals(setOf("ads.example.com", "tracker.io"), hosts)
    }

    @Test
    fun isBlocked_exactMatch() {
        assertTrue(BlocklistRules.isBlocked("ads.example.com", setOf("ads.example.com")))
    }

    @Test
    fun isBlocked_parentDomainMatch() {
        assertTrue(BlocklistRules.isBlocked("ads.a.example.com", setOf("example.com")))
        assertTrue(BlocklistRules.isBlocked("a.b.tracker.io", setOf("tracker.io")))
    }

    @Test
    fun isBlocked_unrelatedHostPasses() {
        assertFalse(BlocklistRules.isBlocked("example.org", setOf("example.com")))
        assertFalse(BlocklistRules.isBlocked("notexample.com", setOf("example.com")))
        assertFalse(BlocklistRules.isBlocked("", setOf("example.com")))
    }
}
