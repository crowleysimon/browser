package com.crowleysimon.browser

import android.os.Looper
import android.view.KeyEvent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.data.PersistenceOutcome
import com.crowleysimon.browser.settings.SettingsStore
import com.crowleysimon.browser.testing.FlowTestBase
import com.crowleysimon.browser.ui.nav.Screen
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Exercises ordered disk outcomes through the real Settings composition and collector. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SettingsOutcomeRaceFlowTest : FlowTestBase() {
    @BindValue @JvmField val dataStore: DataStore<Preferences> = FailingSettingsDataStore().also { it.failWrites = false }
    @Inject lateinit var settings: SettingsStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fault get() = dataStore as FailingSettingsDataStore

    @After fun cancelWriteScope() = scope.cancel()

    @Test
    fun olderFailureCannotRestoreWarningClearedByNewerSuccessfulUiWrite() = runBlocking {
        val firstWriteStarted = CompletableDeferred<Unit>()
        val finishOldWrite = CompletableDeferred<Unit>()
        val latestWriteStarted = CompletableDeferred<Unit>()
        var attempts = 0
        fault.onWrite = {
            when (attempts++) {
                0 -> {
                    firstWriteStarted.complete(Unit)
                    finishOldWrite.await()
                    throw IOException("late older failure")
                }
                1 -> latestWriteStarted.complete(Unit)
            }
        }
        val older = scope.async { settings.setTextZoomPercent(110) }
        withTimeout(5_000) { firstWriteStarted.await() }

        key(KeyEvent.KEYCODE_STAR)
        awaitText("1 ${str(R.string.more_open_bookmarks)}")
        key(KeyEvent.KEYCODE_3)
        awaitText(str(R.string.settings_title))
        assertTop(Screen.Settings)
        awaitText("1 ${str(R.string.settings_search_engine)}: DuckDuckGo")
        awaitText("2 ${str(R.string.settings_text_zoom)}: 110%")
        check(keyConsumed(KeyEvent.KEYCODE_DPAD_DOWN)) { "Settings list did not accept Down" }
        check(keyConsumed(KeyEvent.KEYCODE_DPAD_RIGHT)) { "Settings list did not accept Right" }
        val latestLabel = "2 ${str(R.string.settings_text_zoom)}: 120%"
        // Accept the latest value while the preceding disk write remains deliberately blocked.
        awaitText(latestLabel)
        awaitGone(str(R.string.settings_write_failed))
        assertEquals(false, latestWriteStarted.isCompleted)
        assertEquals(2L, settings.writeOutcome.first().generation)

        finishOldWrite.complete(Unit)
        assertEquals(PersistenceOutcome.FAILED, withTimeout(5_000) { older.await() })
        // The queued write resumes on the foreground dispatcher. Compose's wait can time
        // out without draining a Robolectric Looper from this runBlocking test, so drain
        // it explicitly after the preceding disk write has completed.
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, latestWriteStarted.isCompleted)
        assertEquals(
            SettingsStore.WriteOutcome(2L, PersistenceOutcome.SAVED),
            settings.writeOutcome.first(),
        )

        awaitGone(str(R.string.settings_write_failed))
        awaitText(latestLabel)
        assertEquals(120, settings.textZoomPercent.first())
    }
}
