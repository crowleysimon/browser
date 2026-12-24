package com.crowleysimon.browser.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.crowleysimon.browser.settings.SettingsStore
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.util.Optional
import java.util.UUID
import javax.inject.Singleton

/**
 * Replaces the production store with a REAL DataStore on a uniquely named file,
 * so the settings a flow test drives (engine, zoom, night mode, hint bar) are
 * written and read back through the real serialization while no preference state
 * leaks between test classes — Robolectric shares the app data directory across
 * classes within a run.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SettingsModule::class])
object TestSettingsModule {
    @Provides
    @Singleton
    fun provideSettingsStore(
        @ApplicationContext context: Context,
        configuredDataStore: Optional<DataStore<Preferences>>,
    ): SettingsStore {
        // Optional binding lets a single test inject storage faults without replacing
        // SettingsStore or changing the real DataStore used by every other flow test.
        val dataStore = configuredDataStore.orElseGet {
            PreferenceDataStoreFactory.create {
                context.filesDir.resolve("settings-test-${UUID.randomUUID()}.preferences_pb")
            }
        }
        return SettingsStore(dataStore)
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface TestSettingsOptionalDataStore {
    @BindsOptionalOf
    fun optionalDataStore(): DataStore<Preferences>
}
