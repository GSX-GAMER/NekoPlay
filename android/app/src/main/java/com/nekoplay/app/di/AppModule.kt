package com.nekoplay.app.di

import android.content.Context
import com.nekoplay.app.discord.AndroidDiscordManager
import com.nekoplay.app.discord.DiscordPresenceManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import uniffi.nekoplay_core.NekoplayCore
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideNekoplayCore(@ApplicationContext context: Context): NekoplayCore {
        val dataDir = File(context.filesDir, "nekoplay_core").apply { mkdirs() }
        return NekoplayCore(dataDir.absolutePath)
    }

    /**
     * Compact shared OkHttpClient reused by ExoPlayer, Coil artwork loading, offline downloads,
     * and the optional local Discord companion bridge — eliminating duplicate thread & socket pools.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 2, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {

    @Binds
    @Singleton
    abstract fun bindDiscordPresenceManager(impl: AndroidDiscordManager): DiscordPresenceManager
}
