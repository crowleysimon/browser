package com.crowleysimon.browser.di

import android.content.Context
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.net.HttpDefaults
import com.crowleysimon.browser.testing.BlocklistEndpoint
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.time.Clock
import javax.inject.Singleton
import okhttp3.OkHttpClient

/**
 * Keeps the real network stack — the shared `HttpDefaults` client, the real
 * `BlocklistRules.parse`, the real atomic file write and the real
 * `BlocklistLoader` — and changes only the two things a test must change: where
 * the list is fetched from ([BlocklistEndpoint], a `MockWebServer` in the flow
 * tests) and the minimum host count, which the production 3,000 makes an
 * unaugmentable fixture.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [BlockingModule::class])
object TestBlockingModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient =
        HttpDefaults.client(HttpDefaults.userAgent(context))

    @Provides
    @Singleton
    fun provideBlocklistUpdater(
        client: OkHttpClient,
        @ApplicationContext context: Context,
        clock: Clock,
        loader: BlocklistLoader,
    ): BlocklistUpdater {
        // The production updater writes into `context.filesDir` and the loader
        // reads `context.filesDir/blocklist.txt`; the test must keep that
        // symmetry, or the in-memory refresh would load a different file than
        // the one the update just renamed into place. The flow test cleans the
        // file up afterwards so nothing leaks across classes (Robolectric
        // shares the app data directory across a run).
        return BlocklistUpdater(
            client = client,
            filesDir = context.filesDir,
            clock = clock,
            loader = loader,
            minHosts = 3,
            listUrl = BlocklistEndpoint.url,
        )
    }
}
