package com.crowleysimon.browser.block

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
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

    private fun updater(minHosts: Int = 3000, maxHosts: Int = 200_000, maxBytes: Int = 8 * 1024 * 1024, atomicReplace: (File, File) -> Boolean = { part, target -> part.renameTo(target) }): BlocklistUpdater =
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
            maxHosts = maxHosts,
            maxBytes = maxBytes,
            listUrl = server.url("/list").toString(),
            atomicReplace = atomicReplace,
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
    private val validHosts get() = (1..501).joinToString("\n") { "host-$it.example" }

    @Test fun byteAndRuleCaps_PreserveLastGoodAndTemp() {
        val dir = context.filesDir
        val file = File(dir, "blocklist.txt").apply { writeText(validHosts) }
        state.hosts = BlocklistRules.parse(validHosts)
        server.start()
        val updater = updater(maxBytes = 32, maxHosts = 700)
        server.enqueue(MockResponse().setBody(validHosts))
        assertTrue(runBlocking { updater.update() } is BlocklistUpdater.UpdateResult.Failure)
        assertEquals(validHosts, file.readText())
        assertFalse(file.resolveSibling("blocklist.txt.part").exists())
        val rules = updater(maxHosts = 400, minHosts = 1)
        server.enqueue(MockResponse().setBody(validHosts))
        assertTrue(runBlocking { rules.update() } is BlocklistUpdater.UpdateResult.Failure)
        assertEquals(validHosts, file.readText())
    }

    @Test fun cancelledDownloadIsNonfatalAndKeepsPreviousList() {
        val dir = context.filesDir
        server.start()
        val updater = updater(minHosts = 1)
        server.enqueue(MockResponse().setBody(validHosts).setBodyDelay(1, TimeUnit.SECONDS))
        val original = state.hosts
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val job = scope.launch { updater.update() }
        server.takeRequest(2, TimeUnit.SECONDS) ?: error("download did not start")
        job.cancel()
        assertTrue(runBlocking { withTimeoutOrNull(10_000) { job.join() } != null || job.isCompleted })
        assertFalse(File(dir, BlocklistLoader.FILE_NAME).exists())
        assertEquals(original, state.hosts)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test fun concurrentJoinAndCancellationShareOneSuccessfulDownload() {
        val target = File(context.filesDir, BlocklistLoader.FILE_NAME)
        server.start()
        val updater = updater(minHosts = 1)
        server.enqueue(MockResponse().setBody(validHosts).setBodyDelay(200, TimeUnit.MILLISECONDS))
        runBlocking {
            withTimeout(30_000) {
                val first = kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
                ).launch { updater.update() }
                server.takeRequest(2, TimeUnit.SECONDS) ?: error("download did not start")
                val second = async { updater.update() }
                first.cancel()
                assertTrue(second.await() is BlocklistUpdater.UpdateResult.Ok)
            }
        }
        assertEquals(validHosts, target.readText())
        assertEquals(501, state.hosts.size)
        assertFalse(target.resolveSibling("blocklist.txt.part").exists())
        assertEquals(1, server.requestCount)
    }

    @Test fun renameFailurePreservesKnownGoodContents() {
        val dir = context.filesDir
        val target = File(dir, BlocklistLoader.FILE_NAME).apply { writeText(validHosts) }
        state.hosts = BlocklistRules.parse(validHosts)
        val updater = updater(minHosts = 1, atomicReplace = { _, _ -> false })
        server.start()
        server.enqueue(MockResponse().setBody("replacement.example"))
        assertTrue(runBlocking { updater.update() } is BlocklistUpdater.UpdateResult.Failure)
        assertEquals(validHosts, target.readText())
        assertEquals(501, state.hosts.size)
        assertFalse(File(dir, BlocklistLoader.FILE_NAME + ".part").exists())
    }

    @Test fun exactMaxBytesAcceptsWholeAndSegmentedReadsIdentically() = runBlocking {
        val body = asciiBody(8_000)
        val bodyBytes = body.toByteArray(Charsets.US_ASCII)
        assertEquals(8_000, bodyBytes.size)
        val target = File(context.filesDir, BlocklistLoader.FILE_NAME)
        val part = File(context.filesDir, BlocklistLoader.FILE_NAME + ".part")
        val wholeBody = CappedResponseBody(bodyBytes, readCap = 8_000)
        val segmentedBody = CappedResponseBody(bodyBytes, readCap = 2_048)

        val wholeResult = syntheticUpdater(wholeBody).update(SYNTHETIC_URL)
        assertEquals(BlocklistUpdater.UpdateResult.Ok(3), wholeResult)
        assertEquals(body, target.readText())
        assertEquals(setOf("a.example", "b.example", "c.example"), state.hosts)
        assertFalse(part.exists())
        val wholeContents = target.readText()
        val wholeHosts = state.hosts

        val segmentedResult = syntheticUpdater(segmentedBody).update(SYNTHETIC_URL)
        assertEquals(BlocklistUpdater.UpdateResult.Ok(3), segmentedResult)
        assertEquals(wholeContents, target.readText())
        assertEquals(wholeHosts, state.hosts)
        assertFalse(part.exists())

        assertEquals(listOf(8_000L), wholeBody.readSizes)
        assertEquals(listOf(2_048L, 2_048L, 2_048L, 1_856L), segmentedBody.readSizes)
        assertEquals(1, wholeBody.eofCount)
        assertEquals(1, segmentedBody.eofCount)
    }

    @Test fun oversizeBodyRejectsBothReadShapesAndPreservesPreviousGood() = runBlocking {
        val priorGood = "prior-a.example\nprior-b.example\nprior-c.example\n"
        val priorHosts = BlocklistRules.parse(priorGood)
        val target = File(context.filesDir, BlocklistLoader.FILE_NAME).apply { writeText(priorGood) }
        val part = File(context.filesDir, BlocklistLoader.FILE_NAME + ".part")
        state.hosts = priorHosts
        val bodyBytes = asciiBody(8_001).toByteArray(Charsets.US_ASCII)
        assertEquals(8_001, bodyBytes.size)

        for (readCap in listOf(8_000, 2_048)) {
            val result = syntheticUpdater(CappedResponseBody(bodyBytes, readCap)).update(SYNTHETIC_URL)
            assertEquals(
                "read cap $readCap must reject actual bytes above the boundary",
                BlocklistUpdater.UpdateResult.Failure("response exceeds 8000 bytes"),
                result,
            )
            assertEquals(priorGood, target.readText())
            assertEquals(priorHosts, state.hosts)
            assertFalse(part.exists())
        }
    }

    private fun asciiBody(size: Int): String {
        val hosts = "a.example\nb.example\nc.example\n"
        val padding = size - hosts.length - 2
        require(padding >= 0)
        return hosts + "#" + "x".repeat(padding) + "\n"
    }

    private fun syntheticUpdater(responseBody: CappedResponseBody): BlocklistUpdater {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/plain; charset=utf-8")
                    .header("Content-Length", responseBody.contentLength().toString())
                    .header("X-Test-Response", "c1-fixed-response")
                    .body(responseBody)
                    .build()
            }
            .build()
        return BlocklistUpdater(
            client = client,
            filesDir = context.filesDir,
            clock = clock,
            loader = loader,
            minHosts = 3,
            maxBytes = 8_000,
            listUrl = SYNTHETIC_URL,
        )
    }

    private class CappedResponseBody(
        body: ByteArray,
        private val readCap: Int,
    ) : ResponseBody() {
        private val delegate = Buffer().write(body)
        private val size = body.size.toLong()
        val readSizes = mutableListOf<Long>()
        var eofCount = 0
            private set

        private val cappedSource = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = delegate.read(sink, minOf(byteCount, readCap.toLong()))
                if (read == -1L) eofCount++ else readSizes += read
                return read
            }

            override fun timeout(): Timeout = delegate.timeout()

            override fun close() = delegate.close()
        }
        private val bufferedSource = cappedSource.buffer()

        override fun contentType(): MediaType = "text/plain; charset=utf-8".toMediaType()

        override fun contentLength(): Long = size

        override fun source(): BufferedSource = bufferedSource
    }

    private companion object {
        const val SYNTHETIC_URL = "https://blocklist.test/list"
    }
}

