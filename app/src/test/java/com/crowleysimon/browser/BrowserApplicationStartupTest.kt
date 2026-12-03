package com.crowleysimon.browser

import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.browser.block.BlocklistLoader
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Boots the REAL `BrowserApplication` under Robolectric and asserts the two
 * things its `onCreate` startup block does.
 *
 * This is deliberately **not** a Hilt test: there is no `@HiltAndroidTest`,
 * no `HiltAndroidRule` and no `@CustomTestApplication`. Robolectric is told to
 * instantiate `BrowserApplication` itself via `@Config`, so the product's own
 * `onCreate` runs, and Hilt injects through the *production*
 * `generatedComponent()` — plain generated code that does not need a test rule.
 * (`@CustomTestApplication(BrowserApplication::class)` cannot be used here: it
 * is rejected because `BrowserApplication` is itself `@HiltAndroidApp`, see the
 * task-16 report.) Every other test in the suite keeps `HiltTestApplication`,
 * whose plain `onCreate` never runs these launches.
 *
 * The two assertions are the wiring `guidelines.md` §6 calls out as the failure
 * that has already shipped a broken app once: if the startup block stops doing
 * its jobs, these go red. Nothing here is a fake — the app, its Hilt graph, the
 * production `SettingsStore` and `BlocklistLoader` are all the real ones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = BrowserApplication::class, sdk = [34])
class BrowserApplicationStartupTest {

    private val app: BrowserApplication
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `the real onCreate loads the bundled blocklist`() {
        // `onCreate` launches `blocklistLoader.load()` on an IO scope; with the
        // launch deleted, the state's set stays empty. The host is taken from
        // the bundled Peter Lowe list, so this is that list, not any set.
        awaitUntil("the startup launch to install the parsed blocklist") {
            app.blocklistState.hosts.isNotEmpty()
        }
        assertTrue(
            "the bundled ad_hosts.txt must be the list that landed",
            "doubleclick.net" in app.blocklistState.hosts,
        )
    }

    @Test
    fun `the real onCreate mirrors the stored blocklist setting into the state`() {
        // `BlocklistState.enabled` and the stored default are BOTH true, so at
        // the defaults the mirror is invisible and a deleted collect line would
        // still pass. Drive the store the other way instead: with the mirror
        // present the state follows to false; with the collect deleted it stays
        // at its default true and this times out.
        runBlocking { app.settings.setBlocklistEnabled(false) }

        awaitUntil("the startup collector to mirror the stored setting") {
            !app.blocklistState.enabled
        }
    }

    @Test
    fun `the real onCreate prefers a downloaded blocklist over the bundled one`() {
        // Robolectric creates the Application before any @Before can write to
        // filesDir, so the first startup could only see the bundled asset. Let
        // that first async load finish before touching the file — otherwise it
        // could overwrite the second load — then write the file the real
        // `BlocklistLoader` prefers and invoke the application's own onCreate
        // again: the production startup block runs unmodified through the same
        // real instance and the same Hilt graph.
        awaitUntil("the first startup to install the bundled list") {
            app.blocklistState.hosts.isNotEmpty()
        }
        val downloaded = File(app.filesDir, BlocklistLoader.FILE_NAME)
        downloaded.writeText(
            buildString {
                appendLine("0.0.0.0 downloaded.example")
                appendLine("0.0.0.0 other.example")
            },
        )
        try {
            app.onCreate()

            awaitUntil("the startup launch to install the downloaded list") {
                "downloaded.example" in app.blocklistState.hosts
            }
            assertTrue("other.example" in app.blocklistState.hosts)
            assertFalse(
                "the downloaded list must replace the bundled one",
                "doubleclick.net" in app.blocklistState.hosts,
            )
        } finally {
            downloaded.delete()
        }
    }

    /**
     * Polls [condition] on the test thread until it holds or [timeoutMillis]
     * elapses. The startup work runs on `Dispatchers.IO` (a real thread pool
     * under Robolectric), so the polling sleeps real time, as guidelines §6
     * permits for conditions the wall clock advances.
     */
    private fun awaitUntil(
        what: String,
        timeoutMillis: Long = 5_000,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        if (!condition()) fail("timed out after ${timeoutMillis}ms waiting for $what")
    }
}
