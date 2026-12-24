package com.crowleysimon.browser.ui.tabs

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import com.crowleysimon.browser.ui.tabs.TabManager.Companion.MAX_SNAPSHOT_BYTES
import com.crowleysimon.browser.ui.tabs.TabManager.Companion.MAX_TOTAL_SNAPSHOT_BYTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TabManagerTest {

    @Test
    fun openTab_appendsAndActivatesByDefault() {
        val manager = TabManager()

        val first = manager.openTab("https://one.example/")
        val second = manager.openTab("https://two.example/")

        assertEquals(2, manager.state.value.count)
        assertEquals(second.id, manager.state.value.activeTabId)
        assertEquals(listOf(first.url, second.url), manager.state.value.tabs.map { it.url })
    }

    @Test
    fun openTab_inBackground_keepsCurrentActiveTab() {
        val manager = TabManager()
        val first = manager.openTab("https://one.example/")

        val background = manager.openTab("https://two.example/", activate = false)

        assertEquals(2, manager.state.value.count)
        assertEquals(first.id, manager.state.value.activeTabId)
        assertEquals(background.url, manager.state.value.tabs[1].url)
    }

    @Test
    fun openInActiveOrNew_updatesActiveTabAndClearsSavedState() {
        val manager = TabManager()
        val first = manager.openTab("https://one.example/")
        manager.updateActiveTab(title = "One")
        manager.saveWebViewState(first.id, Bundle().apply { putString("k", "v") })

        val updated = manager.openInActiveOrNew("https://two.example/")

        assertEquals(1, manager.state.value.count)
        assertEquals(first.id, updated.id)
        assertEquals("https://two.example/", updated.url)
        assertEquals("", updated.title)
        assertNull(manager.getWebViewState(first.id))
    }

    @Test
    fun cycleTab_wrapsInBothDirections() {
        val manager = TabManager()
        val first = manager.openTab("https://one.example/")
        val second = manager.openTab("https://two.example/")
        val third = manager.openTab("https://three.example/")
        assertEquals(third.id, manager.state.value.activeTabId)

        assertEquals(first.id, manager.cycleTab(+1)?.id)
        assertEquals(third.id, manager.cycleTab(-1)?.id)
        assertEquals(second.id, manager.cycleTab(-1)?.id)
    }

    @Test
    fun cycleTab_withSingleTab_returnsNull() {
        val manager = TabManager()
        manager.openTab("https://one.example/")

        assertNull(manager.cycleTab(+1))
        assertNull(manager.cycleTab(-1))
    }

    @Test
    fun closeTab_selectsNeighbourAndClearsWhenLastRemoved() {
        val manager = TabManager()
        val first = manager.openTab("https://one.example/")
        val second = manager.openTab("https://two.example/")
        val third = manager.openTab("https://three.example/")

        manager.switchTo(second.id)
        assertEquals(third.id, manager.closeTab(second.id)?.id)
        assertEquals(first.id, manager.closeTab(third.id)?.id)
        assertNull(manager.closeTab(first.id))
        assertEquals(0, manager.state.value.count)
        assertNull(manager.state.value.activeTabId)
    }

    @Test
    fun saveAndRestoreState_preservesTabsActiveIdAndIdsSequence() {
        val original = TabManager()
        val first = original.openTab("https://one.example/")
        original.updateActiveTab(title = "One")
        val second = original.openTab("https://two.example/")
        original.updateActiveTab(title = "Two")
        original.switchTo(first.id)

        val bundle = Bundle()
        original.saveState(bundle)

        val restored = TabManager()
        restored.restoreState(bundle)

        assertEquals(2, restored.state.value.count)
        assertEquals(first.id, restored.state.value.activeTabId)
        assertEquals(
            listOf("https://one.example/" to "One", "https://two.example/" to "Two"),
            restored.state.value.tabs.map { it.url to it.title },
        )

        // New tabs opened after restore must never collide with restored IDs.
        val third = restored.openTab("https://three.example/")
        assertEquals(true, third.id != first.id && third.id != second.id)
    }

    @Test
    fun concurrentOpenOrSwitchTo_sameNewUrl_createsOneTab() {
        repeat(20) {
            val manager = TabManager()
            val threads = 8
            val ready = CountDownLatch(threads)
            val start = CountDownLatch(1)
            val ids = Collections.synchronizedList(mutableListOf<String>())
            val pool = Executors.newFixedThreadPool(threads)
            try {
                repeat(threads) {
                    pool.execute {
                        ready.countDown()
                        start.await()
                        ids += manager.openOrSwitchTo("https://race.example/").id
                    }
                }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                start.countDown()
                pool.shutdown()
                assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
            } finally {
                pool.shutdownNow()
            }
            assertEquals(1, manager.state.value.count)
            assertEquals(1, ids.toSet().size)
        }
    }

    @Test
    fun concurrentReactivationAndTitleUpdate_keepsTheUpdate() {
        repeat(50) {
            val manager = TabManager()
            val first = manager.openTab("https://one.example/")

            val ready = CountDownLatch(2)
            val start = CountDownLatch(1)
            val pool = Executors.newFixedThreadPool(2)
            try {
                pool.execute {
                    ready.countDown()
                    start.await()
                    manager.openOrSwitchTo("https://one.example/")
                }
                pool.execute {
                    ready.countDown()
                    start.await()
                    manager.updateActiveTab(title = "Updated")
                }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                start.countDown()
                pool.shutdown()
                assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
            } finally {
                pool.shutdownNow()
            }
            assertEquals(1, manager.state.value.count)
            assertEquals(first.id, manager.state.value.activeTabId)
            assertEquals("Updated", manager.state.value.activeTab?.title)
        }
    }
    @Test
    fun tabAndSnapshotBudgets_evictOnlyNonactiveAndKeepMetadataBounded() {
        val manager = TabManager(maxTabs = 3, maxSnapshots = 2)
        val first = manager.openTab("https://one.example")
        val second = manager.openTab("https://two.example", activate = false)
        val third = manager.openTab("https://three.example", activate = false)
        manager.saveWebViewState(first.id, Bundle().apply { putString("history", "one") })
        manager.getWebViewState(first.id)
        manager.saveWebViewState(second.id, Bundle().apply { putString("history", "two") })
        manager.saveWebViewState(third.id, Bundle().apply { putString("history", "three") })
        assertNull(manager.state.value.tabs.single { it.id == first.id }.webViewState)
        assertTrue(manager.getWebViewState(second.id) != null)
        manager.openTab("https://four.example")
        assertEquals(3, manager.state.value.count)
        assertEquals("https://four.example", manager.state.value.activeTab?.url)
        assertTrue(manager.state.value.tabs.none { it.id == first.id })
        val state = Bundle(); manager.saveState(state)
        assertEquals(3, state.getParcelableArrayList(TabManager.KEY_TABS, Bundle::class.java)!!.size)
        assertTrue(state.keySet().none { it.contains("webView") })
    }

    @Test
    fun oversizedFreshSnapshot_clearsThePreviousPageAndItsAccounting() {
        val manager = TabManager(maxTabs = 2, maxSnapshots = 1)
        val tab = manager.openTab("https://old.example")
        manager.saveWebViewState(tab.id, Bundle().apply { putString("url", "https://old.example") })
        assertTrue(manager.getWebViewState(tab.id) != null)
        manager.updateActiveTab(url = "https://fresh.example")
        val second = manager.openTab("https://other.example")
        val oversized = Bundle().apply { putByteArray("history", ByteArray(MAX_SNAPSHOT_BYTES)) }
        assertTrue(oversized.deepSize() > MAX_SNAPSHOT_BYTES)

        manager.saveWebViewState(tab.id, oversized)

        assertNull("a rejected save must not restore an older page", manager.getWebViewState(tab.id))
        assertEquals("https://fresh.example", manager.state.value.tabs.single { it.id == tab.id }.url)
        manager.saveWebViewState(second.id, oversized)
        manager.saveWebViewState(tab.id, Bundle().apply { putString("url", "https://fresh.example") })
        assertEquals("https://fresh.example", manager.getWebViewState(tab.id)?.getString("url"))
        assertTrue(manager.state.value.tabs.mapNotNull { it.webViewState }.sumOf { it.deepSize() } <= MAX_TOTAL_SNAPSHOT_BYTES)
    }

    @Test
    fun snapshotByteBudget_survivesRepeatedSavesAndTabNavigation() {
        val manager = TabManager(maxTabs = 10, maxSnapshots = 10)
        val tabs = (1..5).map { manager.openTab("https://$it.example") }
        tabs.forEach { tab ->
            val bundle = Bundle().apply { putByteArray("history", ByteArray(450 * 1024)) }
            assertTrue(bundle.deepSize() <= MAX_SNAPSHOT_BYTES)
            // Saving the same tab repeatedly cannot avoid eviction or inflate its allowance.
            manager.saveWebViewState(tab.id, bundle)
            manager.saveWebViewState(tab.id, bundle)
        }
        val retained = manager.state.value.tabs.mapNotNull { it.webViewState }
        assertTrue(retained.size <= 4)
        assertTrue(retained.sumOf { it.deepSize() } <= MAX_TOTAL_SNAPSHOT_BYTES)
        manager.saveWebViewState(tabs.first().id, Bundle().apply { putString("small", "state") })
        manager.openInActiveOrNew("https://different.example")
        assertTrue(manager.state.value.tabs.mapNotNull { it.webViewState }.sumOf { it.deepSize() } <= MAX_TOTAL_SNAPSHOT_BYTES)
    }

}
