package com.crowleysimon.browser.block

import java.io.File
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

enum class BlocklistStatus { UNKNOWN, UPDATING, UPDATED, FAILED }

/** One updater is application-scoped: automatic and manual callers share this request and write owner. */
class BlocklistUpdater(
    private val client: OkHttpClient,
    private val filesDir: File,
    private val clock: Clock,
    private val loader: BlocklistLoader,
    private val minHosts: Int = DEFAULT_MIN_HOSTS,
    private val maxHosts: Int = DEFAULT_MAX_HOSTS,
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
    private val listUrl: String = LIST_URL,
    private val atomicReplace: (File, File) -> Boolean = { part, target -> part.renameTo(target) },
) {
    sealed interface UpdateResult {
        data class Ok(val count: Int) : UpdateResult
        data class Failure(val reason: String) : UpdateResult
    }

    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheLock = Mutex()
    private val fileLock = Mutex()
    private var active: Deferred<UpdateResult>? = null

    /** Joining callers share one download. Cancelling a waiter cannot cancel another caller's job. */
    suspend fun update(url: String = listUrl): UpdateResult {
        val running = cacheLock.withLock {
            active ?: jobs.async { performUpdate(url) }.also { deferred ->
                active = deferred
                deferred.invokeOnCompletion {
                    jobs.launch { cacheLock.withLock { if (active === deferred) active = null } }
                }
            }
        }
        return running.await()
    }

    private suspend fun performUpdate(url: String): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val body = fetch(url)
            if (body.isNullOrEmpty()) return@withContext UpdateResult.Failure("empty response")
            if (body.contains("<html", ignoreCase = true) || body.contains("<!DOCTYPE", ignoreCase = true)) {
                return@withContext UpdateResult.Failure("not a list (html)")
            }
            val hosts = BlocklistRules.parse(body)
            if (hosts.size < minHosts) return@withContext UpdateResult.Failure("too small: ${hosts.size}")
            if (hosts.size > maxHosts) return@withContext UpdateResult.Failure("too many rules")
            // Only one owner for validate -> atomic replace -> reload. Failed steps
            // cannot delete or document success against the validated last-good list.
            fileLock.withLock {
                ensureActive()
                val part = File(filesDir, BlocklistLoader.FILE_NAME + ".part")
                val target = File(filesDir, BlocklistLoader.FILE_NAME)
                try {
                    part.writeText(body)
                    ensureActive()
                    if (!atomicReplace(part, target)) return@withContext UpdateResult.Failure("rename failed")
                    // Reconciliation is bounded by the accepted bytes and failed reads
                    // leave the UI unchanged; a persisted success is never rolled back.
                    val persisted = BlocklistRules.parse(target.readText())
                    if (persisted != hosts) return@withContext UpdateResult.Failure("persisted list mismatch")
                    loader.load()
                    UpdateResult.Ok(persisted.size)
                } finally {
                    part.delete()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: TooLarge) {
            UpdateResult.Failure("response exceeds $maxBytes bytes")
        } catch (e: IOException) {
            UpdateResult.Failure(e.message ?: "network error")
        }
    }

    /** Bounded incremental read; releases the HTTP body before parsing/commit begins. */
    private fun fetch(url: String): String? = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (!response.isSuccessful) return null
        val source = response.body?.source() ?: return null
        val buffer = Buffer()
        var total = 0L
        try {
            while (true) {
                val newlyReadBytes = source.read(buffer, 8_192)
                if (newlyReadBytes == -1L) break
                if (newlyReadBytes > 0L) total += newlyReadBytes
                if (total > maxBytes) throw TooLarge()
                kotlinx.coroutines.runBlocking { ensureActive() }
            }
            buffer.readUtf8()
        } finally {
            response.body?.close()
        }
    }

    private suspend fun ensureActive() = kotlinx.coroutines.currentCoroutineContext().ensureActive()
    private class TooLarge : IOException()

    companion object {
        const val DEFAULT_MIN_HOSTS = 3_000
        const val DEFAULT_MAX_HOSTS = 200_000
        const val DEFAULT_MAX_BYTES = 8 * 1024 * 1024
        const val LIST_URL = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=plain&showintro=0&mimetype=plaintext"
    }
}
