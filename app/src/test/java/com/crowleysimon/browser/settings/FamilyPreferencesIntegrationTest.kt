package com.crowleysimon.browser.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.browser.FakeHistorySource
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.ui.nav.Navigator
import com.crowleysimon.browser.ui.screens.settings.SettingsKind
import com.crowleysimon.browser.ui.screens.settings.SettingsViewModel
import com.crowleysimon.family.ui.prefs.FamilyPreferencesClient
import com.crowleysimon.family.ui.prefs.FamilyPreferencesContract
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyPreferencesIntegrationTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newStore(context: Context, scope: CoroutineScope): SettingsStore =
        SettingsStore(
            prefs = PreferenceDataStoreFactory.create(scope = scope) {
                File(context.cacheDir, "family-prefs-${UUID.randomUUID()}.preferences_pb")
            },
            familyPreferences = FamilyPreferencesClient.observe(context)
                .shareIn(scope, SharingStarted.Eagerly, replay = 1),
        )

    private fun newViewModel(context: Context, store: SettingsStore): SettingsViewModel {
        val clock = Clock.fixed(Instant.parse("2026-09-20T12:00:00Z"), ZoneId.of("UTC"))
        return SettingsViewModel(
            settings = store,
            history = FakeHistorySource(),
            navigator = Navigator(),
            updater = BlocklistUpdater(
                client = OkHttpClient.Builder()
                    .connectTimeout(2, TimeUnit.SECONDS)
                    .readTimeout(2, TimeUnit.SECONDS)
                    .build(),
                filesDir = File(context.cacheDir, "upd-${UUID.randomUUID()}").apply { mkdirs() },
                clock = clock,
                loader = BlocklistLoader(context),
                minHosts = 3,
            ),
            clock = clock,
        )
    }

    @Test
    fun `falls back to default hint bar when Settings provider is absent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = newStore(context, scope)
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
            assertNull(store.hintBarStyleOverride.first())
            assertFalse(store.isFamilyPreferencesAvailable.first())
            assertFalse(store.hasAppearanceOverride.first())

            store.setHintBarStyle(HintBarStyle.COMPACT)
            assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
            assertEquals(HintBarStyle.COMPACT, store.hintBarStyleOverride.first())
            assertTrue(store.hasAppearanceOverride.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `reflects family provider live updates and gives local overrides precedence until cleared`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Robolectric.buildContentProvider(FakeFamilyPrefsProvider::class.java)
            .create(FamilyPreferencesContract.AUTHORITY)
        FakeFamilyPrefsProvider.theme = "DARK"
        FakeFamilyPrefsProvider.hint = "COMPACT"

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = newStore(context, scope)
        val viewModel = newViewModel(context, store)
        try {
            // Follows family provider when no local override is saved.
            assertTrue(store.isFamilyPreferencesAvailable.first())
            assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
            assertFalse(store.hasAppearanceOverride.first())
            assertFalse(viewModel.canFollowFamily.value)
            assertFalse(viewModel.state.value.rows.any { it.kind == SettingsKind.FOLLOW_FAMILY })

            // Live provider change propagates automatically when following family.
            FakeFamilyPrefsProvider.hint = "OFF"
            context.contentResolver.notifyChange(FamilyPreferencesContract.CONTENT_URI, null)
            shadowOf(Looper.getMainLooper()).idle()
            withContext(Dispatchers.IO) {
                try {
                    withTimeout(20_000) {
                        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first { it == HintBarStyle.OFF })
                    }
                } catch (e: TimeoutCancellationException) {
                    throw AssertionError(
                        "Timed out at [live-update]: read=${FamilyPreferencesClient.read(context)}, " +
                            "hint=${store.hintBarStyle.first()}, avail=${store.isFamilyPreferencesAvailable.first()}",
                        e,
                    )
                }
            }

            // Local override takes precedence over family value and surfaces Follow family row.
            store.setHintBarStyle(HintBarStyle.DEFAULT)
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyleOverride.first())
            assertTrue(store.hasAppearanceOverride.first())
            withContext(Dispatchers.IO) {
                try {
                    withTimeout(20_000) {
                        assertTrue(viewModel.canFollowFamily.first { it })
                        assertTrue(
                            viewModel.state.first { s -> s.rows.any { it.kind == SettingsKind.FOLLOW_FAMILY } }
                                .rows.any { it.kind == SettingsKind.FOLLOW_FAMILY },
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    throw AssertionError(
                        "Timed out at [canFollowFamily-true]: canFollow=${viewModel.canFollowFamily.value}, " +
                            "avail=${store.isFamilyPreferencesAvailable.first()}, " +
                            "hasOverride=${store.hasAppearanceOverride.first()}, " +
                            "hasRow=${viewModel.state.value.rows.any { it.kind == SettingsKind.FOLLOW_FAMILY }}",
                        e,
                    )
                }
            }

            // Activating Follow family clears the override and returns to the family provider value.
            viewModel.activate(SettingsKind.FOLLOW_FAMILY)
            shadowOf(Looper.getMainLooper()).idle()
            withContext(Dispatchers.IO) {
                try {
                    withTimeout(20_000) {
                        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first { it == HintBarStyle.OFF })
                        assertFalse(viewModel.canFollowFamily.first { !it })
                        assertFalse(
                            viewModel.state.first { s -> s.rows.none { it.kind == SettingsKind.FOLLOW_FAMILY } }
                                .rows.any { it.kind == SettingsKind.FOLLOW_FAMILY },
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    throw AssertionError(
                        "Timed out at [clear-overrides]: hint=${store.hintBarStyle.first()}, " +
                            "canFollow=${viewModel.canFollowFamily.value}, " +
                            "override=${store.hintBarStyleOverride.first()}",
                        e,
                    )
                }
            }
            assertNull(store.hintBarStyleOverride.first())
        } finally {
            viewModel.viewModelScope.cancel()
            scope.cancel()
        }
    }

    class FakeFamilyPrefsProvider : ContentProvider() {
        companion object {
            var theme: String = "SYSTEM"
            var hint: String = "DEFAULT"
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor = MatrixCursor(FamilyPreferencesContract.PROJECTION).apply {
            addRow(arrayOf(theme, hint))
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
