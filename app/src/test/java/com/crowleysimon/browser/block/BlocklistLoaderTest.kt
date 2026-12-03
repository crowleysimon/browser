package com.crowleysimon.browser.block

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BlocklistLoaderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        cleanup()
    }

    @After
    fun tearDown() {
        cleanup()
    }

    private fun cleanup() {
        File(context.filesDir, BlocklistLoader.FILE_NAME).delete()
        File(context.filesDir, BlocklistLoader.FILE_NAME + ".part").delete()
    }

    @Test
    fun load_prefersDownloadedFileOverAssets() {
        val downloaded = File(context.filesDir, BlocklistLoader.FILE_NAME)
        downloaded.writeText("downloaded.example.com\n")
        val loader = BlocklistLoader(context)
        val hosts = loader.load()
        assertEquals(setOf("downloaded.example.com"), hosts)
        downloaded.delete()
    }

    @Test
    fun load_fallsBackToBundledAssets() {
        File(context.filesDir, BlocklistLoader.FILE_NAME).delete()
        val loader = BlocklistLoader(context)
        val hosts = loader.load()
        assertTrue("bundled list should have 3000+ hosts", hosts.size >= 3000)
        assertTrue(hosts.contains("2mdn.net"))
    }

    @Test
    fun loader_updatesSharedState() {
        File(context.filesDir, BlocklistLoader.FILE_NAME).delete()
        val state = BlocklistState()
        val loader = BlocklistLoader(context, state)
        loader.load()
        assertTrue(state.hosts.isNotEmpty())
    }
}
