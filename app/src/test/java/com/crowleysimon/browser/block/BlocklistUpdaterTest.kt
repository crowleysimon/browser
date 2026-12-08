package com.crowleysimon.browser.block

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BlocklistUpdaterTest {
    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var state: BlocklistState
    private lateinit var loader: BlocklistLoader
    private val clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        state = BlocklistState()
        loader = BlocklistLoader(context, state)
        cleanup()
    }

    @After
    fun tearDown() {
        server.shutdown()
        cleanup()
    }

    private fun cleanup() {
        File(context.filesDir, BlocklistLoader.FILE_NAME).delete()
        File(context.filesDir, BlocklistLoader.FILE_NAME + ".part").delete()
    }

    private fun updater(minHosts: Int = 3000): BlocklistUpdater =
        BlocklistUpdater(
            client = OkHttpClient.Builder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .writeTimeout(2, TimeUnit.SECONDS)
                .build(),
            filesDir = context.filesDir,
            clock = clock,
            loader = loader,
            minHosts = minHosts,
        )

    @Test
    fun update_validList_writesAtomicallyRefreshesAndReturnsCount() = runBlocking {
        val list = "a.com\nb.com\n\n# comment\nc.com\n"
        server.enqueue(MockResponse().setBody(list))
        server.start()
        val result = updater(minHosts = 3).update(url = server.url("/list").toString())
        assertTrue(result is BlocklistUpdater.UpdateResult.Ok)
        assertEquals(3, (result as BlocklistUpdater.UpdateResult.Ok).count)
        val written = File(context.filesDir, BlocklistLoader.FILE_NAME)
        assertTrue(written.exists())
        assertFalse(File(context.filesDir, BlocklistLoader.FILE_NAME + ".part").exists())
        assertEquals(setOf("a.com", "b.com", "c.com"), state.hosts)
    }

    @Test
    fun update_tooSmallList_fails() = runBlocking {
        server.enqueue(MockResponse().setBody("a.com\nb.com\n"))
        server.start()
        val result = updater(minHosts = 3000).update(url = server.url("/list").toString())
        assertTrue(result is BlocklistUpdater.UpdateResult.Failure)
    }

    @Test
    fun update_htmlBody_fails() = runBlocking {
        server.enqueue(
            MockResponse().setBody("<html><body>" + "h.com\n".repeat(3000) + "</body></html>"),
        )
        server.start()
        val result = updater(minHosts = 3).update(url = server.url("/list").toString())
        assertTrue(result is BlocklistUpdater.UpdateResult.Failure)
    }

    @Test
    fun update_httpError_fails() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        server.start()
        val result = updater(minHosts = 3).update(url = server.url("/list").toString())
        assertTrue(result is BlocklistUpdater.UpdateResult.Failure)
    }

    @Test
    fun update_connectionRefused_fails() = runBlocking {
        server.start()
        val port = server.url("/").port
        server.shutdown()
        val result = updater(minHosts = 3).update(url = "http://127.0.0.1:$port/list")
        assertTrue(result is BlocklistUpdater.UpdateResult.Failure)
    }
}
