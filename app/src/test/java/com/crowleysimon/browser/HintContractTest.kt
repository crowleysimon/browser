package com.crowleysimon.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Family guidelines §1: every displayed HintBar chip must stay tappable as the
 * touch fallback for its key. A `Hint` constructed without `onClick` renders
 * disabled, so catch it at the source for every screen instead of only the
 * states a flow test happens to visit.
 */
class HintContractTest {
    @Test
    fun everyHintBuiltByAppScreensHasAnOnClick() {
        val screensDir = listOf(
            File("src/main/java/com/crowleysimon/browser/ui/screens"),
            File("app/src/main/java/com/crowleysimon/browser/ui/screens"),
        ).first { it.isDirectory }

        var checked = 0
        screensDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                Regex("""\bSoftkey\s*\(""").findAll(text).forEach { match ->
                    val start = match.range.last
                    var depth = 1
                    var end = start + 1
                    while (end < text.length && depth > 0) {
                        when (text[end]) {
                            '(' -> depth += 1
                            ')' -> depth -= 1
                        }
                        end += 1
                    }
                    val call = text.substring(match.range.first, end)
                    assertTrue(
                        "${file.name} builds an inert Softkey without onClick: $call",
                        call.contains("onClick"),
                    )
                    checked += 1
                }
            }

        assertTrue("expected to inspect screen Softkey calls", checked > 0)
    }
}
