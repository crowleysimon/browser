package com.crowleysimon.browser.di

import android.content.Context
import com.crowleysimon.browser.block.BlocklistLoader
import com.crowleysimon.browser.block.BlocklistUpdater
import com.crowleysimon.browser.net.HttpDefaults
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object BlockingModule {
    @Provides
    @Singleton
    fun okHttpClient(@ApplicationContext context: Context): OkHttpClient =
        HttpDefaults.client(HttpDefaults.userAgent(context))

    @Provides
    @Singleton
    fun blocklistUpdater(
        client: OkHttpClient,
        @ApplicationContext context: Context,
        clock: Clock,
        loader: BlocklistLoader,
    ): BlocklistUpdater = BlocklistUpdater(
        client = client,
        filesDir = context.filesDir,
        clock = clock,
        loader = loader,
    )
}
