package com.crowleysimon.browser.block

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared, mutable blocking state read by the WebView client's accessor
 * lambdas; written by the loader and the settings collector.
 */
@Singleton
class BlocklistState @Inject constructor() {
    @Volatile var hosts: Set<String> = emptySet()
    @Volatile var enabled: Boolean = true
}

/**
 * Loads the blocklist preferring a downloaded file (manual update), falling
 * back to the bundled asset.
 */
@Singleton
class BlocklistLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val state: BlocklistState = BlocklistState(),
) {
    /** Parses and installs the list into [state]; returns the parsed hosts. */
    fun load(): Set<String> {
        val hosts = readList()
        state.hosts = hosts
        return hosts
    }

    private fun readList(): Set<String> {
        val downloaded = File(context.filesDir, FILE_NAME)
        if (downloaded.exists()) {
            return BlocklistRules.parse(downloaded.readText())
        }
        val asset = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        return BlocklistRules.parse(asset)
    }

    companion object {
        const val FILE_NAME = "blocklist.txt"
        const val ASSET_NAME = "ad_hosts.txt"
    }
}
