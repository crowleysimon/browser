package com.crowleysimon.browser.block

import java.io.File
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class BlocklistStatus { UNKNOWN, UPDATING, UPDATED, FAILED }

/** Manual blocklist update: fetch over the network, validate, atomically write
 * `filesDir/blocklist.txt`, refresh the in-memory set.
 */
class BlocklistUpdater(
    private val client: OkHttpClient,
    private val filesDir: File,
    private val clock: Clock,
    private val loader: BlocklistLoader,
    private val minHosts: Int = DEFAULT_MIN_HOSTS,
    private val listUrl: String = LIST_URL,
) {
    sealed interface UpdateResult {
        data class Ok(val count: Int) : UpdateResult
        data class Failure(val reason: String) : UpdateResult
    }

    suspend fun update(url: String = listUrl): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val body = fetch(url)
            if (body.isNullOrEmpty()) return@withContext UpdateResult.Failure("empty response")
            if (body.contains("<html", ignoreCase = true) || body.contains("<!DOCTYPE", ignoreCase = true)) {
                return@withContext UpdateResult.Failure("not a list (html)")
            }
            val hosts = BlocklistRules.parse(body)
            if (hosts.size < minHosts) {
                return@withContext UpdateResult.Failure("too small: ${hosts.size}")
            }
            val target = File(filesDir, BlocklistLoader.FILE_NAME)
            val part = File(filesDir, BlocklistLoader.FILE_NAME + ".part")
            part.writeText(body)
            if (!part.renameTo(target)) {
                part.delete()
                return@withContext UpdateResult.Failure("rename failed")
            }
            loader.load()
            UpdateResult.Ok(hosts.size)
        } catch (e: IOException) {
            UpdateResult.Failure(e.message ?: "network error")
        }
    }

    private fun fetch(url: String): String? {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.string()
        }
    }

    companion object {
        const val DEFAULT_MIN_HOSTS = 3_000
        const val LIST_URL =
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=plain&showintro=0&mimetype=plaintext"
    }
}
