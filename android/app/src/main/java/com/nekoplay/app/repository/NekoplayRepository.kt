package com.nekoplay.app.repository

import android.content.Context
import android.util.Log
import com.nekoplay.app.auth.SecureSessionStore
import com.nekoplay.app.domain.AccountInfo
import com.nekoplay.app.domain.ArtistDetail
import com.nekoplay.app.domain.ArtistLink
import com.nekoplay.app.domain.ArtistReleaseShelf
import com.nekoplay.app.domain.CardItem
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.ChannelItem
import com.nekoplay.app.domain.CollectionDetail
import com.nekoplay.app.domain.CountryOption
import com.nekoplay.app.domain.DownloadEntry
import com.nekoplay.app.domain.EqPreset
import com.nekoplay.app.domain.ExplorePage
import com.nekoplay.app.domain.ExternalAccount
import com.nekoplay.app.domain.ExternalPlaylistDetail
import com.nekoplay.app.domain.ExternalPlaylistSummary
import com.nekoplay.app.domain.ExternalTrack
import com.nekoplay.app.domain.HomePage
import com.nekoplay.app.domain.LibraryContent
import com.nekoplay.app.domain.ListenAgainPage
import com.nekoplay.app.domain.LyricLine
import com.nekoplay.app.domain.LyricSource
import com.nekoplay.app.domain.LyricWord
import com.nekoplay.app.domain.LyricsBundle
import com.nekoplay.app.domain.MonochromeStatus
import com.nekoplay.app.domain.MoodCategoryPage
import com.nekoplay.app.domain.MoodChip
import com.nekoplay.app.domain.MoodGroup
import com.nekoplay.app.domain.MoodItem
import com.nekoplay.app.domain.ResolvedLink
import com.nekoplay.app.domain.SearchMoreResult
import com.nekoplay.app.domain.SearchResults
import com.nekoplay.app.domain.SearchSuggestions
import com.nekoplay.app.domain.Shelf
import com.nekoplay.app.domain.ShelfContent
import com.nekoplay.app.domain.SkipSegment
import com.nekoplay.app.domain.SongCredit
import com.nekoplay.app.domain.SongRatingState
import com.nekoplay.app.domain.StreamSource
import com.nekoplay.app.domain.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import uniffi.nekoplay_core.AccountInfoDto
import uniffi.nekoplay_core.ArtistPageDto
import uniffi.nekoplay_core.CardDto
import uniffi.nekoplay_core.CardTargetDto
import uniffi.nekoplay_core.CollectionDto
import uniffi.nekoplay_core.ExternalAccountDto
import uniffi.nekoplay_core.ExternalPlaylistDetailDto
import uniffi.nekoplay_core.ExternalTrackDto
import uniffi.nekoplay_core.HomePageDto
import uniffi.nekoplay_core.LyricsSetDto
import uniffi.nekoplay_core.NekoplayCore
import uniffi.nekoplay_core.ResolvedLinkDto
import uniffi.nekoplay_core.ShelfContentDto
import uniffi.nekoplay_core.ShelfDto
import uniffi.nekoplay_core.StreamInfoDto
import uniffi.nekoplay_core.TrackDto
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reworked asynchronous repository (v3.0) bridging Android UI/Services to Rust `nekoplay_core`:
 * - Bounded in-memory TTL stream URL cache + background next-track pre-fetcher for instant starts.
 * - Multi-tier source-error fallback stream resolution.
 * - Multi-service account & playlist integration (YouTube Music, Spotify, Deezer, Apple Music, Amazon Music).
 */
@Singleton
class NekoplayRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val core: NekoplayCore,
    private val sessionStore: SecureSessionStore,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _account = MutableStateFlow(AccountInfo(signedIn = false))
    val account: StateFlow<AccountInfo> = _account.asStateFlow()

    private val _downloads = MutableStateFlow<List<DownloadEntry>>(emptyList())
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    private val _spotifyAccount = MutableStateFlow<ExternalAccount?>(null)
    val spotifyAccount: StateFlow<ExternalAccount?> = _spotifyAccount.asStateFlow()

    private val _deezerAccount = MutableStateFlow<ExternalAccount?>(null)
    val deezerAccount: StateFlow<ExternalAccount?> = _deezerAccount.asStateFlow()

    private data class CachedStream(val source: StreamSource, val cachedAtMs: Long)
    private data class CachedSearch(val results: SearchResults, val cachedAtMs: Long)
    private data class CachedFlacSearch(val tracks: List<Track>, val cachedAtMs: Long)

    // Bounded LRU/TTL stream URL cache (max 48 entries, 20-minute TTL) for near-instant song switching.
    private val streamCache = object : LinkedHashMap<String, CachedStream>(56, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStream>?): Boolean =
            size > MAX_STREAM_CACHE_ENTRIES
    }

    // Bounded LRU/TTL search caches (3 min YTM / 5 min Monochrome) for instant tab switches & re-queries.
    private val searchCache = object : LinkedHashMap<String, CachedSearch>(28, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>?): Boolean =
            size > MAX_SEARCH_CACHE_ENTRIES
    }
    private val monochromeSearchCache = object : LinkedHashMap<String, CachedFlacSearch>(28, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedFlacSearch>?): Boolean =
            size > MAX_SEARCH_CACHE_ENTRIES
    }

    private val downloadsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply {
            mkdirs()
        }

    private val downloadsIndexFile: File
        get() = File(downloadsDir, "index.json")

    suspend fun initialize(): Unit = withContext(Dispatchers.IO) {
        loadDownloadsIndex()
        val savedSession = sessionStore.loadSessionJson()
        if (!savedSession.isNullOrBlank()) {
            runCatching { core.restoreSessionJson(savedSession) }
                .onSuccess { dto ->
                    persistRotatedSession(dto.sessionJson)
                    _account.value = dto.toDomain()
                }
                .onFailure { err ->
                    Log.w(TAG, "Failed to restore saved YouTube Music session: ${err.message}")
                    _account.value = AccountInfo(signedIn = false)
                }
        }
    }

    // ---- Discovery & Explore ----

    suspend fun getHome(params: String? = null, includeVideos: Boolean = false): Result<HomePage> =
        ioResult {
            core.getHome(params, includeVideos).toDomain().also { syncSessionIfSignedIn() }
        }

    suspend fun getHomeMore(continuation: String, includeVideos: Boolean = false): Result<HomePage> =
        ioResult {
            core.getHomeMore(continuation, includeVideos).toDomain()
        }

    suspend fun getExplore(country: String? = null): Result<ExplorePage> = ioResult {
        val dto = core.getExplore(country)
        ExplorePage(
            newAlbums = dto.newAlbums.map { it.toDomain() },
            chartPlaylists = dto.chartPlaylists.map { it.toDomain() },
            topSongs = dto.topSongs.map { it.toDomain() },
            countries = dto.countries.map { CountryOption(it.code, it.selected) },
            moodGroups = dto.moodGroups.map { g ->
                MoodGroup(
                    title = g.title,
                    moods = g.moods.map { m -> MoodItem(m.title, m.params, m.colorArgb.toLong()) }
                )
            }
        )
    }

    suspend fun getMoodCategory(params: String): Result<MoodCategoryPage> = ioResult {
        val dto = core.getMoodCategory(params)
        MoodCategoryPage(
            title = dto.title,
            params = dto.params,
            shelves = dto.shelves.map { it.toDomain() }
        )
    }

    suspend fun getListenAgain(params: String? = null): Result<ListenAgainPage> = ioResult {
        val dto = core.getListenAgain(params)
        ListenAgainPage(
            cards = dto.cards.map { it.toDomain() },
            continuation = dto.continuation
        )
    }

    // ---- Search & Link Resolution ----

    suspend fun search(query: String): Result<SearchResults> = ioResult {
        val normKey = query.trim().lowercase()
        val now = System.currentTimeMillis()
        synchronized(searchCache) {
            searchCache[normKey]?.takeIf { now - it.cachedAtMs < SEARCH_CACHE_TTL_MS }?.results
        }?.let { return@ioResult it }

        val dto = core.search(query)
        val mapped = SearchResults(
            query = dto.query,
            topResult = dto.topResult?.toDomain(),
            songs = dto.songs.map { it.toDomain() },
            videos = dto.videos.map { it.toDomain() },
            albums = dto.albums.map { it.toDomain() },
            artists = dto.artists.map { it.toDomain() },
            playlists = dto.playlists.map { it.toDomain() },
            songsContinuation = dto.songsContinuation
        )
        val hasAnyResults = mapped.topResult != null ||
            mapped.songs.isNotEmpty() ||
            mapped.videos.isNotEmpty() ||
            mapped.albums.isNotEmpty() ||
            mapped.artists.isNotEmpty() ||
            mapped.playlists.isNotEmpty()
        if (hasAnyResults) {
            synchronized(searchCache) {
                searchCache[normKey] = CachedSearch(mapped, System.currentTimeMillis())
            }
        }
        mapped
    }

    suspend fun searchMore(continuation: String): Result<SearchMoreResult> = ioResult {
        val dto = core.searchMore(continuation)
        SearchMoreResult(
            tracks = dto.tracks.map { it.toDomain() },
            continuation = dto.continuation
        )
    }

    suspend fun getSearchSuggestions(input: String): Result<SearchSuggestions> = ioResult {
        val dto = core.getSearchSuggestions(input)
        SearchSuggestions(
            queries = dto.queries,
            cards = dto.cards.map { it.toDomain() }
        )
    }

    suspend fun resolveLink(text: String): Result<ResolvedLink?> = ioResult {
        when (val dto = core.resolveLink(text)) {
            is ResolvedLinkDto.Song -> ResolvedLink.Song(dto.track.toDomain())
            is ResolvedLinkDto.Album -> ResolvedLink.Album(dto.id)
            is ResolvedLinkDto.Playlist -> ResolvedLink.Playlist(dto.id)
            is ResolvedLinkDto.Artist -> ResolvedLink.Artist(dto.id)
            null -> null
        }
    }

    suspend fun getAlbum(albumId: String): Result<CollectionDetail> = ioResult {
        core.getAlbum(albumId).toDomain()
    }

    suspend fun getPlaylist(playlistId: String, limit: Int? = null): Result<CollectionDetail> =
        ioResult {
            core.getPlaylist(playlistId, limit?.toUInt()).toDomain()
        }

    suspend fun getArtist(artistId: String): Result<ArtistDetail> = ioResult {
        core.getArtist(artistId).toDomain()
    }

    suspend fun getRadio(videoId: String, mixId: String? = null, limit: Int = 25): Result<List<Track>> =
        ioResult {
            core.getRadio(videoId, mixId, limit.toUInt()).map { it.toDomain() }
        }

    suspend fun getRelated(videoId: String): Result<List<Shelf>> = ioResult {
        core.getRelated(videoId).map { it.toDomain() }
    }

    suspend fun getSongCredits(videoId: String): Result<List<SongCredit>> = ioResult {
        core.getSongCredits(videoId).map { SongCredit(it.role, it.names) }
    }

    suspend fun getSponsorBlockSegments(videoId: String): Result<List<SkipSegment>> = ioResult {
        core.getSponsorblockSegments(videoId).map {
            SkipSegment(it.startSecs, it.endSecs, it.videoDurationSecs)
        }
    }

    suspend fun getLyrics(track: Track): Result<LyricsBundle> = ioResult {
        core.getLyrics(
            videoId = track.id,
            title = track.title,
            artist = track.artistLine,
            album = track.albumName,
            durationSecs = track.durationSecs?.toUInt()
        ).toDomain()
    }

    suspend fun searchLyricsManual(
        videoId: String,
        title: String,
        artist: String,
        album: String? = null,
        durationSecs: Int? = null
    ): Result<LyricsBundle> = ioResult {
        core.searchLyricsManual(videoId, title, artist, album, durationSecs?.toUInt()).toDomain()
    }

    // ---- Stream Resolution, Caching, Pre-Fetch & Scrobbling ----

    fun getCachedFormatTag(videoId: String): String? {
        if (findLocalDownload(videoId) != null) return "OFFLINE"
        val now = System.currentTimeMillis()
        synchronized(streamCache) {
            return streamCache.entries
                .filter { (k, v) -> k.startsWith("$videoId|") && now - v.cachedAtMs < STREAM_CACHE_TTL_MS }
                .maxByOrNull { it.value.cachedAtMs }
                ?.value?.source?.shortFormatTag
        }
    }

    fun invalidateStreamCache(videoId: String) {
        synchronized(streamCache) {
            val keys = streamCache.keys.filter { it == videoId || it.startsWith("$videoId|") }
            keys.forEach { streamCache.remove(it) }
        }
    }

    private fun buildStreamCacheKey(
        trackId: String,
        preferFlac: Boolean,
        hiResFlac: Boolean,
        preferOpus: Boolean
    ): String = "$trackId|flac=$preferFlac|hires=$hiResFlac|opus=$preferOpus"

    suspend fun resolveStream(
        track: Track,
        preferOpus: Boolean,
        preferFlac: Boolean = false,
        hiResFlac: Boolean = true,
        monochromeInstanceUrl: String? = null,
        fallbackTier: Int = 0,
        forceRefresh: Boolean = false
    ): Result<StreamSource> = ioResult {
        val local = findLocalDownload(track.id)
        if (local != null && File(local.filePath).exists() && !forceRefresh) {
            val isFlacFile = local.filePath.endsWith(".flac")
            return@ioResult StreamSource(
                videoId = track.id,
                url = File(local.filePath).toURI().toString(),
                isHls = false,
                isDash = false,
                isFlac = isFlacFile,
                bitDepth = if (isFlacFile) 16 else null,
                sampleRateHz = if (isFlacFile) 44_100 else null,
                userAgent = "Nekoplay/Android",
                origin = null,
                mimeType = when {
                    isFlacFile -> "audio/flac"
                    local.filePath.endsWith(".webm") -> "audio/webm"
                    else -> "audio/mp4"
                },
                durationMs = track.durationMs,
                contentLength = local.sizeBytes,
                loudnessDb = null,
                isOpus = local.filePath.endsWith(".webm"),
                itag = 0,
                bitrateBps = null,
                sourceClient = "offline_download"
            )
        }

        val cacheKey = buildStreamCacheKey(track.id, preferFlac, hiResFlac, preferOpus)
        val now = System.currentTimeMillis()
        if (fallbackTier == 0 && !forceRefresh) {
            val cached = synchronized(streamCache) { streamCache[cacheKey] }
            if (cached != null && now - cached.cachedAtMs < STREAM_CACHE_TTL_MS) {
                return@ioResult cached.source
            }
        }

        val resolved = core.resolveStreamWithFlac(
            videoId = track.id,
            title = track.title,
            artist = track.artistLine,
            durationSecs = track.durationSecs?.toUInt(),
            preferOpus = preferOpus,
            preferFlac = preferFlac,
            hiResFlac = hiResFlac,
            monochromeInstanceUrl = monochromeInstanceUrl?.takeIf { it.isNotBlank() },
            fallbackTier = fallbackTier.toUInt()
        ).toDomain()
        syncSessionIfSignedIn()
        synchronized(streamCache) {
            streamCache[cacheKey] = CachedStream(resolved, System.currentTimeMillis())
        }
        resolved
    }

    suspend fun prefetchStream(
        track: Track,
        preferOpus: Boolean,
        preferFlac: Boolean = false,
        hiResFlac: Boolean = true,
        monochromeInstanceUrl: String? = null
    ) {
        withContext(Dispatchers.IO) {
            if (findLocalDownload(track.id) != null) return@withContext
            val cacheKey = buildStreamCacheKey(track.id, preferFlac, hiResFlac, preferOpus)
            val now = System.currentTimeMillis()
            val alreadyFresh = synchronized(streamCache) {
                streamCache[cacheKey]?.let { now - it.cachedAtMs < STREAM_CACHE_TTL_MS } == true
            }
            if (alreadyFresh) return@withContext
            runCatching {
                val resolved = core.resolveStreamWithFlac(
                    videoId = track.id,
                    title = track.title,
                    artist = track.artistLine,
                    durationSecs = track.durationSecs?.toUInt(),
                    preferOpus = preferOpus,
                    preferFlac = preferFlac,
                    hiResFlac = hiResFlac,
                    monochromeInstanceUrl = monochromeInstanceUrl?.takeIf { it.isNotBlank() },
                    fallbackTier = 0u
                ).toDomain()
                synchronized(streamCache) {
                    streamCache[cacheKey] = CachedStream(resolved, System.currentTimeMillis())
                }
            }
        }
    }

    suspend fun searchMonochrome(query: String, customInstanceUrl: String? = null): Result<List<Track>> = ioResult {
        val cleanCustom = customInstanceUrl?.takeIf { it.isNotBlank() }
        val cacheKey = "${query.trim().lowercase()}|${cleanCustom.orEmpty()}"
        val now = System.currentTimeMillis()
        synchronized(monochromeSearchCache) {
            monochromeSearchCache[cacheKey]?.takeIf { now - it.cachedAtMs < MONO_SEARCH_CACHE_TTL_MS }?.tracks
        }?.let { return@ioResult it }

        val tracks = core.searchMonochromeTracks(query, cleanCustom).map { it.toDomain() }
        if (tracks.isNotEmpty()) {
            synchronized(monochromeSearchCache) {
                monochromeSearchCache[cacheKey] = CachedFlacSearch(tracks, System.currentTimeMillis())
            }
        }
        tracks
    }

    suspend fun testMonochromeSource(customInstanceUrl: String? = null): MonochromeStatus =
        withContext(Dispatchers.IO) {
            val dto = core.testMonochromeSource(customInstanceUrl?.takeIf { it.isNotBlank() })
            MonochromeStatus(
                reachableCount = dto.reachableCount.toInt(),
                totalChecked = dto.totalChecked.toInt(),
                activeInstance = dto.activeInstance,
                latencyMs = dto.latencyMs?.toLong(),
                summary = dto.summary
            )
        }

    suspend fun reportPlay(videoId: String) {
        withContext(Dispatchers.IO) {
            runCatching { core.reportPlay(videoId) }
        }
    }

    suspend fun submitListenBrainz(track: Track, serverUrl: String, nowPlaying: Boolean): Result<Unit> =
        ioResult {
            val token = sessionStore.loadListenBrainzToken()
                ?: throw IllegalStateException("ListenBrainz token not configured")
            core.submitListenbrainz(
                token = token,
                serverUrl = serverUrl.takeIf { it.isNotBlank() },
                artist = track.artistLine,
                track = track.title,
                album = track.albumName,
                durationSecs = track.durationSecs?.toUInt(),
                nowPlaying = nowPlaying
            )
        }

    fun saveListenBrainzToken(token: String) {
        if (token.isBlank()) sessionStore.clearListenBrainzToken()
        else sessionStore.saveListenBrainzToken(token.trim())
    }

    fun hasListenBrainzToken(): Boolean = !sessionStore.loadListenBrainzToken().isNullOrBlank()

    // ---- Multi-Service External Accounts & Playlist Importer ----

    suspend fun refreshExternalAccounts(): Unit = withContext(Dispatchers.IO) {
        val spDc = sessionStore.loadSpotifyCookie()
        if (!spDc.isNullOrBlank() && _spotifyAccount.value == null) {
            runCatching { core.spotifyGetAccount(spDc).toDomain() }
                .onSuccess { _spotifyAccount.value = it }
                .onFailure { Log.w(TAG, "Saved Spotify session refresh failed: ${it.message}") }
        }
        val deezerUid = sessionStore.loadDeezerUserId()
        if (!deezerUid.isNullOrBlank() && _deezerAccount.value == null) {
            runCatching { core.deezerGetUserPlaylists(deezerUid).toDomain() }
                .onSuccess { _deezerAccount.value = it }
                .onFailure { Log.w(TAG, "Saved Deezer refresh failed: ${it.message}") }
        }
    }

    suspend fun connectSpotifyWithCookie(spDc: String): Result<ExternalAccount> = ioResult {
        val clean = spDc.trim()
        val acc = core.spotifyGetAccount(clean).toDomain()
        sessionStore.saveSpotifyCookie(clean)
        _spotifyAccount.value = acc
        acc
    }

    suspend fun disconnectSpotify(): Unit = withContext(Dispatchers.IO) {
        sessionStore.clearSpotifyCookie()
        _spotifyAccount.value = null
    }

    suspend fun loadSpotifyPlaylist(playlistIdOrUrl: String, isLiked: Boolean = false): Result<ExternalPlaylistDetail> =
        ioResult {
            val spDc = sessionStore.loadSpotifyCookie()
            core.spotifyGetPlaylist(spDc, playlistIdOrUrl, isLiked).toDomain()
        }

    suspend fun connectDeezerUser(userIdOrUrl: String): Result<ExternalAccount> = ioResult {
        val acc = core.deezerGetUserPlaylists(userIdOrUrl.trim()).toDomain()
        sessionStore.saveDeezerUserId(userIdOrUrl.trim())
        _deezerAccount.value = acc
        acc
    }

    suspend fun disconnectDeezer(): Unit = withContext(Dispatchers.IO) {
        sessionStore.clearDeezerUserId()
        _deezerAccount.value = null
    }

    suspend fun loadDeezerPlaylist(playlistIdOrUrl: String): Result<ExternalPlaylistDetail> = ioResult {
        core.deezerGetPlaylist(playlistIdOrUrl).toDomain()
    }

    suspend fun fetchPublicPlaylistUrl(url: String): Result<ExternalPlaylistDetail> = ioResult {
        val spDc = sessionStore.loadSpotifyCookie()
        core.fetchPublicPlaylistUrl(url.trim(), spDc).toDomain()
    }

    suspend fun matchExternalTracks(tracks: List<ExternalTrack>): Result<List<Track>> = ioResult {
        val dtos = tracks.map {
            ExternalTrackDto(
                title = it.title,
                artist = it.artist,
                album = it.album,
                durationSecs = it.durationSecs?.toUInt(),
                thumbnailUrl = it.thumbnailUrl
            )
        }
        core.matchExternalTracks(dtos).map { it.toDomain() }
    }

    // ---- Library & Mutations ----

    suspend fun getLibrary(): Result<LibraryContent> = ioResult {
        val dto = core.getLibrary()
        LibraryContent(
            playlists = dto.playlists.map { it.toDomain() },
            albums = dto.albums.map { it.toDomain() },
            artists = dto.artists.map { it.toDomain() },
            likedSongsPlaylistId = dto.likedSongsPlaylistId
        )
    }

    suspend fun getLikedSongs(limit: Int? = 200): Result<CollectionDetail> = ioResult {
        core.getLikedSongs(limit?.toUInt()).toDomain()
    }

    suspend fun getHistory(): Result<List<Track>> = ioResult {
        core.getHistory().map { it.toDomain() }
    }

    suspend fun getUploads(): Result<List<Track>> = ioResult {
        core.getUploads().map { it.toDomain() }
    }

    suspend fun getSongRating(videoId: String): Result<SongRatingState> = ioResult {
        when (core.getSongRating(videoId)) {
            "like" -> SongRatingState.LIKE
            "dislike" -> SongRatingState.DISLIKE
            else -> SongRatingState.NONE
        }
    }

    suspend fun setLike(videoId: String, like: Boolean): Result<Unit> = ioResult {
        core.setLike(videoId, like)
    }

    suspend fun dislike(videoId: String): Result<Unit> = ioResult {
        core.dislike(videoId)
    }

    suspend fun setSubscribed(channelId: String, subscribed: Boolean): Result<Unit> = ioResult {
        core.setSubscribed(channelId, subscribed)
    }

    suspend fun saveCollection(playlistId: String, save: Boolean): Result<Unit> = ioResult {
        core.saveCollection(playlistId, save)
    }

    suspend fun createPlaylist(title: String, videoIds: List<String> = emptyList()): Result<String> = ioResult {
        core.createPlaylist(title, videoIds)
    }

    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>): Result<Boolean> = ioResult {
        core.addToPlaylist(playlistId, videoIds)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): Result<Unit> =
        ioResult {
            core.removeFromPlaylist(playlistId, videoId, setVideoId)
        }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> = ioResult {
        core.deletePlaylist(playlistId)
    }

    // ---- Offline Downloads ----

    suspend fun downloadTrack(track: Track, preferOpus: Boolean): Result<DownloadEntry> = ioResult {
        val existing = findLocalDownload(track.id)
        if (existing != null && File(existing.filePath).exists()) {
            return@ioResult existing
        }
        val stream = core.resolveStream(track.id, preferOpus, 0u).toDomain()
        if (stream.isHls) {
            throw IllegalStateException("HLS-only stream cannot be saved as a direct offline file")
        }
        val ext = if (stream.isOpus) "webm" else "m4a"
        val targetFile = File(downloadsDir, "${track.id}.$ext")
        val tmpFile = File(downloadsDir, "${track.id}.$ext.part")

        val request = Request.Builder()
            .url(stream.url)
            .header("User-Agent", stream.userAgent)
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Download failed with HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty audio response")
            body.byteStream().use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }

        val entry = DownloadEntry(
            track = track.copy(localFilePath = targetFile.absolutePath),
            filePath = targetFile.absolutePath,
            sizeBytes = targetFile.length(),
            downloadedAtMs = System.currentTimeMillis()
        )
        val updated = (_downloads.value.filterNot { it.track.id == track.id }) + entry
        _downloads.value = updated
        saveDownloadsIndex(updated)
        entry
    }

    suspend fun deleteDownload(videoId: String): Unit = withContext(Dispatchers.IO) {
        val current = _downloads.value
        current.find { it.track.id == videoId }?.let { entry ->
            runCatching { File(entry.filePath).delete() }
        }
        val updated = current.filterNot { it.track.id == videoId }
        _downloads.value = updated
        saveDownloadsIndex(updated)
    }

    fun findLocalDownload(videoId: String): DownloadEntry? =
        _downloads.value.firstOrNull { it.track.id == videoId }

    private fun loadDownloadsIndex() {
        if (!downloadsIndexFile.exists()) return
        runCatching {
            val entries = json.decodeFromString<List<DownloadEntry>>(downloadsIndexFile.readText())
            _downloads.value = entries.filter { File(it.filePath).exists() }
        }.onFailure {
            Log.w(TAG, "Failed to read downloads index: ${it.message}")
        }
    }

    private fun saveDownloadsIndex(entries: List<DownloadEntry>) {
        runCatching {
            downloadsIndexFile.writeText(json.encodeToString(entries))
        }
    }

    // ---- Account & Settings ----

    suspend fun signInWithCookie(cookie: String): Result<AccountInfo> = ioResult {
        val dto = core.signInWithCookie(cookie)
        persistRotatedSession(dto.sessionJson)
        synchronized(streamCache) { streamCache.clear() }
        dto.toDomain().also { _account.value = it }
    }

    suspend fun refreshAccountInfo(): Result<AccountInfo> = ioResult {
        val dto = core.getAccountInfo()
        persistRotatedSession(dto.sessionJson)
        dto.toDomain().also { _account.value = it }
    }

    suspend fun getChannels(): Result<List<ChannelItem>> = ioResult {
        core.getChannels().map {
            ChannelItem(
                pageId = it.pageId,
                name = it.name,
                handle = it.handle,
                selected = it.selected
            )
        }
    }

    suspend fun switchChannel(pageId: String?): Result<AccountInfo> = ioResult {
        val updatedJson = core.switchChannel(pageId)
        persistRotatedSession(updatedJson)
        val info = core.getAccountInfo().toDomain()
        _account.value = info
        info
    }

    suspend fun signOut(): Unit = withContext(Dispatchers.IO) {
        core.signOut()
        sessionStore.clear()
        synchronized(streamCache) { streamCache.clear() }
        _account.value = AccountInfo(signedIn = false)
    }

    fun applyBackendSettings(showPodcasts: Boolean, restrictedMode: Boolean) {
        core.setShowPodcasts(showPodcasts)
        core.setRestrictedMode(restrictedMode)
    }

    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        synchronized(streamCache) { streamCache.clear() }
        synchronized(searchCache) { searchCache.clear() }
        synchronized(monochromeSearchCache) { monochromeSearchCache.clear() }
        core.clearCache().toLong()
    }

    fun getEqPresets(): List<EqPreset> = uniffi.nekoplay_core.getEqPresets().map {
        EqPreset(name = it.name, gainsDb = it.gainsDb)
    }

    fun getEqBandsHz(): List<Float> = uniffi.nekoplay_core.getEqBandsHz()

    private fun syncSessionIfSignedIn() {
        if (core.isSignedIn()) {
            persistRotatedSession(core.exportSessionJson())
        }
    }

    private fun persistRotatedSession(sessionJson: String?) {
        if (!sessionJson.isNullOrBlank()) {
            sessionStore.saveSessionJson(sessionJson)
        }
    }

    private suspend inline fun <T> ioResult(crossinline block: () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching { block() }
        }

    // ---- DTO Mappers ----

    private fun ExternalAccountDto.toDomain(): ExternalAccount = ExternalAccount(
        service = service,
        displayName = displayName,
        playlists = playlists.map {
            ExternalPlaylistSummary(
                service = it.service,
                id = it.id,
                name = it.name,
                owner = it.owner,
                trackCount = it.trackCount?.toInt(),
                thumbnailUrl = it.thumbnailUrl,
                isLiked = it.isLiked
            )
        }
    )

    private fun ExternalPlaylistDetailDto.toDomain(): ExternalPlaylistDetail = ExternalPlaylistDetail(
        service = service,
        id = id,
        name = name,
        owner = owner,
        thumbnailUrl = thumbnailUrl,
        tracks = tracks.map {
            ExternalTrack(
                title = it.title,
                artist = it.artist,
                album = it.album,
                durationSecs = it.durationSecs?.toInt(),
                thumbnailUrl = it.thumbnailUrl
            )
        }
    )

    private fun TrackDto.toDomain(): Track = Track(
        id = id,
        title = title,
        artistLine = artistLine,
        artists = artists.map { ArtistLink(it.name, it.id) },
        albumName = albumName,
        albumId = albumId,
        durationSecs = durationSecs?.toInt(),
        thumbnailUrl = thumbnailUrl,
        trackNr = trackNr?.toInt(),
        explicit = explicit,
        isVideo = isVideo,
        setVideoId = setVideoId
    )

    private fun CardDto.toDomain(): CardItem = CardItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        target = when (val t = target) {
            is CardTargetDto.Song -> CardTarget.Song(t.track.toDomain())
            is CardTargetDto.Album -> CardTarget.Album(t.id)
            is CardTargetDto.Playlist -> CardTarget.Playlist(t.id)
            is CardTargetDto.Artist -> CardTarget.Artist(t.id)
        },
        round = round
    )

    private fun ShelfDto.toDomain(): Shelf = Shelf(
        title = title,
        strapline = strapline,
        moreBrowseId = moreBrowseId,
        moreParams = moreParams,
        content = when (val c = content) {
            is ShelfContentDto.Cards -> ShelfContent.Cards(c.cards.map { it.toDomain() })
            is ShelfContentDto.Songs -> ShelfContent.Songs(c.tracks.map { it.toDomain() }, c.episodes)
        }
    )

    private fun HomePageDto.toDomain(): HomePage = HomePage(
        chips = chips.map { MoodChip(it.title, it.params, it.selected) },
        shelves = shelves.map { it.toDomain() },
        continuation = continuation
    )

    private fun CollectionDto.toDomain(): CollectionDetail = CollectionDetail(
        id = id,
        isAlbum = isAlbum,
        saveId = saveId,
        mixId = mixId,
        title = title,
        subtitle = subtitle,
        artists = artists.map { ArtistLink(it.name, it.id) },
        description = description,
        thumbnailUrl = thumbnailUrl,
        tracks = tracks.map { it.toDomain() },
        owned = owned,
        count = count?.toLong()
    )

    private fun ArtistPageDto.toDomain(): ArtistDetail = ArtistDetail(
        id = id,
        name = name,
        bannerUrl = bannerUrl,
        subscribers = subscribers?.toLong(),
        monthlyAudience = monthlyAudience?.toLong(),
        subscribed = subscribed,
        channelId = channelId,
        mixId = mixId,
        description = description,
        topTracks = topTracks.map { it.toDomain() },
        topPlaylistId = topPlaylistId,
        releases = releases.map { ArtistReleaseShelf(it.title, it.cards.map { c -> c.toDomain() }) },
        playlists = playlists.map { it.toDomain() },
        similarArtists = similarArtists.map { it.toDomain() }
    )

    private fun AccountInfoDto.toDomain(): AccountInfo = AccountInfo(
        signedIn = signedIn,
        name = name,
        avatarUrl = avatarUrl,
        channelId = channelId
    )

    private fun StreamInfoDto.toDomain(): StreamSource = StreamSource(
        videoId = videoId,
        url = url,
        isHls = isHls,
        isDash = isDash,
        isFlac = isFlac,
        bitDepth = bitDepth?.toInt(),
        sampleRateHz = sampleRateHz?.toInt(),
        userAgent = userAgent,
        origin = origin,
        mimeType = mimeType,
        durationMs = durationMs.toLong(),
        contentLength = contentLength.toLong(),
        loudnessDb = loudnessDb,
        isOpus = isOpus,
        itag = itag.toInt(),
        bitrateBps = bitrateBps?.toLong(),
        sourceClient = sourceClient
    )

    private fun LyricsSetDto.toDomain(): LyricsBundle = LyricsBundle(
        videoId = videoId,
        sources = sources.map { src ->
            LyricSource(
                provider = src.provider,
                syncKind = src.syncKind,
                language = src.language,
                lines = src.lines.map { line ->
                    LyricLine(
                        startMs = line.startMs,
                        durationMs = line.durationMs,
                        text = line.text,
                        words = line.words.map { w ->
                            LyricWord(
                                startMs = w.startMs,
                                durationMs = w.durationMs,
                                text = w.text
                            )
                        }
                    )
                }
            )
        }
    )

    companion object {
        private const val TAG = "NekoplayRepository"
        private const val MAX_STREAM_CACHE_ENTRIES = 48
        private const val MAX_SEARCH_CACHE_ENTRIES = 24
        private const val STREAM_CACHE_TTL_MS = 20L * 60L * 1000L
        private const val SEARCH_CACHE_TTL_MS = 3L * 60L * 1000L
        private const val MONO_SEARCH_CACHE_TTL_MS = 5L * 60L * 1000L
    }
}
