package com.sonora.audio.remote

import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.SettingsStore
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Unified repository (Phase 5): merges all enabled sources
 * concurrently. Each source runs under supervisorScope + runCatching
 * with an overall timeout, so one slow or dead source never blocks or
 * fails the others (spec bug-prevention rule 5).
 *
 * v1.1.1: ONE search call per source per query. Albums/artists are
 * derived from those tracks (Local, Jamendo, Archive items) or from
 * dedicated endpoints only where they carry different content
 * (Audius playlists/users, Archive multi-song playlists). The
 * v1.1.0 shape fired search+albums+artists per source, and the
 * Archive/Jamendo implementations re-ran the full search for each —
 * a 3x request burst that timed out on mobile networks and silently
 * returned nothing. Per-source status strings ride along so the UI
 * can say WHICH source failed instead of showing one blank result.
 */
class MusicRepository(
    val local: LocalSource,
    val archive: ArchiveSource,
    val jamendo: JamendoSource,
    val audius: AudiusSource,
    val saavn: SaavnSource,
    private val settings: SettingsStore,
) {
    data class UnifiedResults(
        val tracks: List<AudioTrack>,
        val albums: List<AlbumInfo>,
        val artists: List<ArtistInfo>,
        val perSourceTracks: Map<String, List<AudioTrack>>,
        val sourceStatus: Map<String, String> = emptyMap(),
    )

    /**
     * v1.1.17: fetch-time stamps for Saavn stream URLs (track id →
     * epoch ms of the network fetch that produced the URL the app
     * is holding). Every repository fetch that returns Saavn
     * tracks stamps them; [refreshStreamTrack] then reuses a URL
     * whose stamp is still inside SonoraLogic.STREAM_URL_FRESH_MS
     * instead of paying a network round trip — the v1.1.9 blanket
     * play-time refresh made every list tap wait on the mirror
     * (the "songs take time to select" report). The map is
     * in-memory only: after process death nothing is stamped, so a
     * restored queue refreshes exactly as it did before v1.1.17.
     */
    private val streamFetchedAt =
        java.util.concurrent.ConcurrentHashMap<String, Long>()

    // v1.1.36: grouped movie/private songs by card key, so a
    // movie tap can play its full grouped list even when album
    // detail is unavailable. In-memory; refilled on movies().
    private val movieGroupSongs =
        java.util.concurrent.ConcurrentHashMap<String, List<AudioTrack>>()

    /**
     * v1.1.18 (Workstream D): the Home suggestion language the
     * user picked on Home (SettingsStore.suggestionLanguageKey).
     * Every Home feed below re-aims its queries at this language;
     * Search-facing paths pass the Telugu default explicitly and
     * never read this.
     */
    private val suggestionLanguage: SonoraLogic.SuggestionLanguage
        get() = SonoraLogic.suggestionLanguage(settings.suggestionLanguageKey)

    /** Records "now" as the fetch time of every Saavn track in [tracks]. */
    private fun stampStreamUrls(tracks: List<AudioTrack>): List<AudioTrack> {
        val now = System.currentTimeMillis()
        for (t in tracks) {
            if (t.sourceType == SourceTypes.SAAVN) streamFetchedAt[t.id] = now
        }
        return tracks
    }

    /**
     * True when [track]'s stream URL may be used without a network
     * re-check. Non-Saavn sources use stable URLs and are always
     * "fresh"; a Saavn track is fresh only inside the window after
     * the fetch that produced it (see [stampStreamUrls]).
     */
    fun isStreamUrlFresh(track: AudioTrack): Boolean {
        if (track.sourceType != SourceTypes.SAAVN) return true
        return SonoraLogic.streamUrlFresh(
            streamFetchedAt[track.id] ?: 0L,
            System.currentTimeMillis(),
        )
    }

    private fun enabledSources(): List<MusicSource> {
        val out = ArrayList<MusicSource>()
        // Offline-only mode (Phase 8): remote catalogs pause entirely.
        if (settings.offlineOnly) {
            if (settings.sourceLocal) out += local
            return out
        }
        // v1.1.2: Saavn leads the merge order — it is the catalog that
        // carries the user's Telugu film music, so its exact matches
        // must headline "All" results.
        if (settings.sourceSaavn) out += saavn
        if (settings.sourceLocal) out += local
        if (settings.sourceArchive) out += archive
        if (settings.sourceAudius) out += audius
        if (settings.sourceJamendo && jamendo.isConfigured()) out += jamendo
        return out
    }

    /** Status line for one source after a search (UI display). */
    fun statusOf(sourceType: String, count: Int): String {
        val src: MusicSource = when (sourceType) {
            SourceTypes.SAAVN -> saavn
            SourceTypes.LOCAL -> local
            SourceTypes.ARCHIVE -> archive
            SourceTypes.AUDIUS -> audius
            SourceTypes.JAMENDO -> jamendo
            else -> return ""
        }
        return statusFor(src, count)
    }

    private fun statusFor(src: MusicSource, count: Int): String {
        // v1.1.9 (brand sweep): status lines are user-facing — the
        // neutral display name ("Online" for SAAVN) is used.
        val name = SonoraLogic.sourceDisplayName(src.sourceType)
        // v1.1.9 (AUDIT P1-4): SEARCH-scoped error, not the shared
        // lastError that trending/detail/context calls also write.
        val err = src.lastSearchError
        return when {
            err != null && count == 0 -> "$name: connection failed"
            count == 0 -> "$name: no results"
            else -> "$name: $count"
        }
    }

    suspend fun searchAll(query: String): UnifiedResults = supervisorScope {
        val sources = enabledSources()
        // One search per source.
        val trackJobs = sources.map { src ->
            src to async {
                runCatching {
                    withTimeoutOrNull(90_000) { src.search(query) } ?: emptyList()
                }.getOrDefault(emptyList())
            }
        }
        // Audius albums/artists are separate content (playlists, users) — keep those calls.
        val audiusAlbums = async {
            if (audius in sources) runCatching {
                withTimeoutOrNull(25_000) { audius.getAlbums(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }
        val audiusArtists = async {
            if (audius in sources) runCatching {
                withTimeoutOrNull(25_000) { audius.getArtists(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }
        // Archive multi-song playlists reuse the same (mutex-cached) search pass.
        val archivePlaylists = async {
            if (archive in sources) runCatching {
                withTimeoutOrNull(40_000) { archive.playlists(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }
        // v1.1.2: Saavn albums/playlists/artists are separate endpoints
        // with different content (like Audius) — fetch them alongside.
        val saavnAlbums = async {
            if (saavn in sources) runCatching {
                withTimeoutOrNull(25_000) { saavn.getAlbums(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }
        val saavnPlaylists = async {
            if (saavn in sources) runCatching {
                withTimeoutOrNull(25_000) { saavn.playlists(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }
        val saavnArtists = async {
            if (saavn in sources) runCatching {
                withTimeoutOrNull(25_000) { saavn.getArtists(query) } ?: emptyList()
            }.getOrDefault(emptyList()) else emptyList()
        }

        val perSource = LinkedHashMap<String, List<AudioTrack>>()
        val status = LinkedHashMap<String, String>()
        val allTracks = ArrayList<List<AudioTrack>>()
        val albums = ArrayList<AlbumInfo>()
        val artists = ArrayList<ArtistInfo>()
        for ((src, job) in trackJobs) {
            val list = stampStreamUrls(job.await())
            perSource[src.sourceType] = list
            status[src.sourceType] = statusFor(src, list.size)
            allTracks += list
            when (src.sourceType) {
                SourceTypes.LOCAL, SourceTypes.JAMENDO -> {
                    val (al, ar) = SonoraLogic.groupLocal(list)
                    albums += al
                    artists += ar
                }
                SourceTypes.ARCHIVE -> {
                    // Item albums; playlists (below) replace them when present.
                    albums += list.map {
                        AlbumInfo(
                            key = "archive_album_" + it.id, name = it.title, artist = it.artist,
                            artworkUri = it.artworkUri, trackCount = 1, sourceType = SourceTypes.ARCHIVE,
                        )
                    }
                    artists += list.groupBy { it.artist.lowercase() }.values.map { group ->
                        val first = group.first()
                        ArtistInfo(
                            key = "archive_artist_" + first.artist.lowercase(), name = first.artist,
                            artworkUri = first.artworkUri, trackCount = group.size,
                            sourceType = SourceTypes.ARCHIVE,
                        )
                    }
                }
            }
        }
        val playlists = archivePlaylists.await()
        if (playlists.isNotEmpty()) {
            // Movie/album items first; drop the single-track pseudo-albums they duplicate.
            val playlistNames = playlists.map { it.name.lowercase() }.toSet()
            albums.removeAll { it.sourceType == SourceTypes.ARCHIVE && it.name.lowercase() in playlistNames }
            albums.addAll(0, playlists)
        }
        albums += audiusAlbums.await()
        artists += audiusArtists.await()
        // Saavn cards headline the Albums/Artists sections (its exact
        // album matches are what the user searches for).
        val sAlbums = saavnAlbums.await()
        val sPlaylists = saavnPlaylists.await()
        if (sAlbums.isNotEmpty() || sPlaylists.isNotEmpty()) {
            albums.addAll(0, sPlaylists + sAlbums)
        }
        val sArtists = saavnArtists.await()
        if (sArtists.isNotEmpty()) artists.addAll(0, sArtists)
        val mergedSearch = SonoraLogic.promoteHiResFlac(
            SonoraLogic.mergeTracks(*allTracks.toTypedArray()),
        )
        val dedupedSearch = SonoraLogic.dedupeSongs(mergedSearch)
        if (mergedSearch.size != dedupedSearch.size) {
            DiagLog.log(
                "repo",
                "search: removed ${mergedSearch.size - dedupedSearch.size} duplicate song(s)",
            )
        }
        UnifiedResults(
            tracks = dedupedSearch,
            albums = albums.distinctBy { it.key },
            artists = artists.distinctBy { it.key },
            perSourceTracks = perSource,
            sourceStatus = status,
        )
    }

    /**
     * v1.1.3 (item 17): one chunk of the deep Saavn trending feed
     * (query-chunk pagination — see SaavnSource.trendingChunk).
     * Empty when Saavn is off / offline-only, or the chunk is past
     * the end of the query list.
     */
    /** v1.1.32: today's trending rotation seed (day + pull-refresh count). */
    fun trendingSeed(): Long = SonoraLogic.trendingRotationSeed(
        epochDay = System.currentTimeMillis() / 86_400_000L,
        refreshCount = settings.trendingRefreshCount,
    )

    suspend fun trendingChunk(
        chunkIndex: Int,
        recentIds: Set<String> = emptySet(),
    ): List<AudioTrack> {
        if (!settings.sourceSaavn || settings.offlineOnly) return emptyList()
        if (chunkIndex >= SaavnSource.TRENDING_CHUNKS) return emptyList()
        return runCatching {
            // v1.1.18 (D): the Home Trending page follows the
            // suggestion language. v1.1.32: rotated queries, and
            // the first chunk's order rotates with the day.
            val seed = trendingSeed()
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            if (chunkIndex == 0) {
                val chart = runCatching {
                    withTimeoutOrNull(40_000) {
                        saavn.chartTracks(suggestionLanguage)
                    } ?: emptyList()
                }.getOrDefault(emptyList())
                val chartClean = SonoraLogic.cleanTrending(
                    stampStreamUrls(chart), seed, recentIds, year,
                    fromChart = true,
                )
                if (chartClean.size >= 10) {
                    DiagLog.log(
                        "repo",
                        "trending source=chart playlists (${chartClean.size} fresh hits)",
                    )
                    chartClean
                } else {
                    DiagLog.log(
                        "repo",
                        "trending source=latest queries fallback (chart=${chartClean.size})",
                    )
                    val list = withTimeoutOrNull(40_000) {
                        saavn.trendingChunk(
                            0, suggestionLanguage,
                            rotation = (seed % 16).toInt(),
                        )
                    } ?: emptyList()
                    SonoraLogic.cleanTrending(stampStreamUrls(list), seed, recentIds, year)
                }
            } else {
                val list = withTimeoutOrNull(40_000) {
                    saavn.trendingChunk(
                        chunkIndex, suggestionLanguage,
                        rotation = (seed % 16).toInt(),
                    )
                } ?: emptyList()
                SonoraLogic.dedupeTrending(
                    SonoraLogic.dedupeSongs(
                        SonoraLogic.freshTrending(
                            stampStreamUrls(list), year, fromChart = false,
                        ),
                    ),
                )
            }
        }.getOrDefault(emptyList())
    }

    // v1.1.34: searchContextQueue is REMOVED. User order
    // 24 Dec 2026: a Search tap plays the tapped song, then NEXT
    // jumps to the Trending list and loops through it — never the
    // search results in order, never an album/artist context queue.
    // The old fallback to this function was one root cause of the
    // "search loop not working" report.

    /** Number of trending chunks the feed can serve. */
    fun trendingChunks(): Int = SaavnSource.TRENDING_CHUNKS

    /**
     * v1.1.3: full results for ONE remote source chip — tracks plus
     * that source's albums / playlists / artists, so the Search
     * category tabs (Songs / Albums / Artists / Playlists) have real
     * content under every chip, not only under "All".
     */
    suspend fun searchSourceFull(sourceType: String, query: String): UnifiedResults = supervisorScope {
        suspend fun <T> callList(block: suspend () -> List<T>): List<T> =
            runCatching { withTimeoutOrNull(40_000) { block() } }
                .getOrNull() ?: emptyList()

        val tracksD = async { callList { searchSource(sourceType, query) } }
        val albums = ArrayList<AlbumInfo>()
        val artists = ArrayList<ArtistInfo>()
        when (sourceType) {
            SourceTypes.SAAVN -> {
                val a = async { callList { saavn.getAlbums(query) } }
                val p = async { callList { saavn.playlists(query) } }
                val ar = async { callList { saavn.getArtists(query) } }
                albums += p.await() + a.await()
                artists += ar.await()
            }
            SourceTypes.AUDIUS -> {
                val a = async { callList { audius.getAlbums(query) } }
                val ar = async { callList { audius.getArtists(query) } }
                albums += a.await()
                artists += ar.await()
            }
            SourceTypes.ARCHIVE -> {
                val p = async { callList { archive.playlists(query) } }
                val tracks = tracksD.await()
                val (al, ar) = deriveArchiveAlbumsArtists(tracks)
                albums += al
                artists += ar
                val playlists = p.await()
                if (playlists.isNotEmpty()) {
                    val names = playlists.map { it.name.lowercase() }.toSet()
                    albums.removeAll { it.name.lowercase() in names }
                    albums.addAll(0, playlists)
                }
                return@supervisorScope UnifiedResults(
                    tracks = SonoraLogic.promoteHiResFlac(tracks),
                    albums = albums.distinctBy { it.key },
                    artists = artists.distinctBy { it.key },
                    perSourceTracks = mapOf(sourceType to tracks),
                    sourceStatus = mapOf(sourceType to statusOf(sourceType, tracks.size)),
                )
            }
            SourceTypes.JAMENDO -> {
                val tracks = tracksD.await()
                val (al, ar) = SonoraLogic.groupLocal(tracks)
                return@supervisorScope UnifiedResults(
                    tracks = tracks,
                    albums = al, artists = ar,
                    perSourceTracks = mapOf(sourceType to tracks),
                    sourceStatus = mapOf(sourceType to statusOf(sourceType, tracks.size)),
                )
            }
            else -> {
                val tracks = tracksD.await()
                return@supervisorScope UnifiedResults(
                    tracks = tracks, albums = emptyList(), artists = emptyList(),
                    perSourceTracks = mapOf(sourceType to tracks),
                    sourceStatus = mapOf(sourceType to statusOf(sourceType, tracks.size)),
                )
            }
        }
        val tracks = tracksD.await()
        UnifiedResults(
            tracks = SonoraLogic.dedupeSongs(SonoraLogic.promoteHiResFlac(tracks)),
            albums = albums.distinctBy { it.key },
            artists = artists.distinctBy { it.key },
            perSourceTracks = mapOf(sourceType to tracks),
            sourceStatus = mapOf(sourceType to statusOf(sourceType, tracks.size)),
        )
    }

    /** Archive albums/artists derived from one search pass (shared by searchAll + searchSourceFull). */
    private fun deriveArchiveAlbumsArtists(
        list: List<AudioTrack>,
    ): Pair<List<AlbumInfo>, List<ArtistInfo>> {
        val albums = list.map {
            AlbumInfo(
                key = "archive_album_" + it.id, name = it.title, artist = it.artist,
                artworkUri = it.artworkUri, trackCount = 1, sourceType = SourceTypes.ARCHIVE,
            )
        }
        val artists = list.groupBy { it.artist.lowercase() }.values.map { group ->
            val first = group.first()
            ArtistInfo(
                key = "archive_artist_" + first.artist.lowercase(), name = first.artist,
                artworkUri = first.artworkUri, trackCount = group.size,
                sourceType = SourceTypes.ARCHIVE,
            )
        }
        return albums to artists
    }

    suspend fun searchSource(sourceType: String, query: String): List<AudioTrack> {
        val src: MusicSource = when (sourceType) {
            SourceTypes.SAAVN -> saavn
            SourceTypes.LOCAL -> local
            SourceTypes.ARCHIVE -> archive
            SourceTypes.AUDIUS -> audius
            SourceTypes.JAMENDO -> jamendo
            else -> return emptyList()
        }
        return runCatching {
            val list = withTimeoutOrNull(40_000) { src.search(query) } ?: emptyList()
            stampStreamUrls(list)
        }.getOrDefault(emptyList())
    }

    /**
     * v1.1.5: re-resolves a Saavn track at PLAY time. Saavn stream
     * URLs are signed CDN links captured when the track was fetched;
     * a queue restored hours later (the persisted payload carries the
     * old URL) can hold a dead link, and the player then errors on a
     * song that "should" play. A fresh /api/songs/{id} fetch returns
     * the same track with a live URL. Any failure keeps the stored
     * track — the refresh is an upgrade, never a gate. Other sources
     * use stable URLs and are returned unchanged.
     */
    /**
     * v1.1.17: [force] bypasses the freshness window. The normal
     * path trusts a URL fetched within the window (no network at
     * all); the playback-ERROR path passes force = true, because a
     * link that just failed must be re-resolved even when its
     * stamp looks young — that forced retry is the self-heal the
     * freshness window must never suppress.
     */
    suspend fun refreshStreamTrack(track: AudioTrack, force: Boolean = false): AudioTrack {
        if (track.sourceType != SourceTypes.SAAVN) return track
        if (!force && isStreamUrlFresh(track)) return track
        val fresh = runCatching {
            withTimeoutOrNull(4_000) { saavn.getTrack(track.id) }
        }.getOrNull()
        return when {
            fresh == null -> {
                DiagLog.log("saavn", "play-time URL refresh failed for ${track.id}; stored URL kept")
                track
            }
            fresh.mediaUri == track.mediaUri -> {
                // The mirror still serves the same URL: it was
                // fetched just now, so the stamp renews either way.
                stampStreamUrls(listOf(track))
                track
            }
            else -> {
                DiagLog.log("saavn", "play-time URL refreshed for ${track.id}")
                stampStreamUrls(listOf(fresh))
                fresh
            }
        }
    }

    suspend fun trending(sourceType: String): List<AudioTrack> {
        val src: MusicSource = when (sourceType) {
            SourceTypes.SAAVN -> saavn
            SourceTypes.ARCHIVE -> archive
            SourceTypes.AUDIUS -> audius
            SourceTypes.JAMENDO -> jamendo
            else -> return emptyList()
        }
        return runCatching {
            val list = withTimeoutOrNull(25_000) { src.getTrending() } ?: emptyList()
            SonoraLogic.dedupeSongs(stampStreamUrls(list)) // item 19: Home rails deduped too
        }.getOrDefault(emptyList())
    }

    /** v1.1.1: full track list behind a remote album/playlist card. */
    suspend fun albumTracksFor(album: AlbumInfo): List<AudioTrack> = stampStreamUrls(runCatching {
        when {
            // v1.1.36: grouped movie/private card. Prefer the real
            // album detail (all songs); fall back to grouped songs
            // plus a movie-name song search filtered to this movie.
            album.key.startsWith("saavn_movie_") ||
                album.key.startsWith("saavn_private_") ->
                movieCardTracks(album)
            // v1.1.11: a Saavn playlist now pages to its full length
            // (up to 10 responses), so it gets a longer budget than
            // the single-fetch branches — a timeout here would
            // discard pages already loaded.
            album.sourceType == SourceTypes.SAAVN &&
                album.key.startsWith("saavn_playlist_") ->
                withTimeoutOrNull(120_000) {
                    saavn.playlistTracks(album.key.removePrefix("saavn_playlist_"))
                } ?: emptyList()
            else -> withTimeoutOrNull(40_000) {
                when {
                    album.sourceType == SourceTypes.ARCHIVE -> {
                        val identifier = album.key
                            .removePrefix("archive_playlist_")
                            .removePrefix("archive_album_archive_")
                            .removePrefix("archive_album_")
                        archive.albumTracks(identifier)
                    }
                    album.sourceType == SourceTypes.AUDIUS ->
                        audius.playlistTracks(album.key.substringAfterLast('_'))
                    album.sourceType == SourceTypes.SAAVN ->
                        saavn.albumTracks(album.key.removePrefix("saavn_album_"))
                    else -> emptyList()
                }
            } ?: emptyList()
        }
    }.getOrDefault(emptyList())).let { raw ->
        // v1.1.34: movie/album song list fingerprint-deduped.
        val tracks = SonoraLogic.dedupeSongs(raw)
        if (raw.size != tracks.size) {
            DiagLog.log(
                "repo",
                "album ${album.key}: removed ${raw.size - tracks.size} duplicate song(s)",
            )
        }
        if (tracks.isEmpty()) {
            DiagLog.log("repo", "albumTracksFor ${album.key} returned 0 tracks")
        }
        tracks
    }

    /**
     * v1.1.36: Home "<Language> Movies & Private Songs" (LAST
     * section) + See-all page. SONG-FIRST: fetch songs (chart +
     * latest/new/trending/top/movie/private queries), classify
     * and group by real movie name (SonoraLogic.groupMovieSongs).
     * Album search is not used — it returns single-song albums
     * named after the song, which made the random list the user
     * rejected. Counts: grouped unique songs, raised to the full
     * album-detail count when the seed album is fetchable.
     */
    suspend fun movies(): List<AlbumInfo> = withContext(Dispatchers.IO) {
        if (settings.offlineOnly || !settings.sourceSaavn) return@withContext emptyList()
        val language = suggestionLanguage
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val songs = runCatching {
            withTimeoutOrNull(45_000) { saavn.movieSongs(language, year) }
                ?: emptyList()
        }.getOrDefault(emptyList())
        if (songs.isEmpty()) return@withContext emptyList()
        val groups = SonoraLogic.groupMovieSongs(
            stampStreamUrls(songs), language.label,
        )
        val freshKeys = groups.map { it.card.key }.toSet()
        groups.forEach { movieGroupSongs[it.card.key] = it.songs }
        movieGroupSongs.keys.retainAll(freshKeys)
        // v1.1.41 count-match: fetch the seed album's real tracks
        // now, merge them into the group, and set the card count
        // to the merged list size — the exact list the detail
        // page shows. (Before: count was the grouped size or the
        // album size, detail merged both plus a search, so a
        // "1 song" card opened to many songs.)
        val cards = supervisorScope {
            groups.map { group ->
                async {
                    val seed = group.card.seedAlbumKey
                        .removePrefix("saavn_album_")
                    if (seed.isBlank() || group.card.isPrivate) {
                        group.card.copy(
                            trackCount = maxOf(1, group.songs.size),
                        )
                    } else {
                        val detail = withTimeoutOrNull(6_000) {
                            runCatching { saavn.albumTracks(seed) }
                                .getOrDefault(emptyList())
                        } ?: emptyList()
                        val merged = SonoraLogic.mergeMovieDetail(
                            group.songs, stampStreamUrls(detail),
                            group.card.name,
                        )
                        movieGroupSongs[group.card.key] = merged
                        group.card.copy(
                            trackCount = maxOf(1, merged.size),
                        )
                    }
                }
            }.map { it.await() }
        }
        val out = SonoraLogic.cleanMovies(cards)
        DiagLog.log(
            "repo",
            "movies v1.1.36: ${songs.size} songs -> " +
                "${out.count { !it.isPrivate }} movies, " +
                "${out.count { it.isPrivate }} private",
        )
        out
    }

    /**
     * Full song list behind a grouped movie/private card.
     * v1.1.41: this is the same merged list the card count was
     * computed from in movies() — no extra search expansion, so
     * count and detail always match. Only a cold cache (grouped
     * songs lost) falls back to seed-album detail / search.
     */
    private suspend fun movieCardTracks(album: AlbumInfo): List<AudioTrack> {
        val grouped = movieGroupSongs[album.key].orEmpty()
        if (grouped.isNotEmpty()) return grouped
        val seed = album.seedAlbumKey.removePrefix("saavn_album_")
        if (seed.isNotBlank()) {
            val detail = withTimeoutOrNull(30_000) {
                runCatching { saavn.albumTracks(seed) }
                    .getOrDefault(emptyList())
            } ?: emptyList()
            if (detail.isNotEmpty()) {
                return SonoraLogic.mergeMovieDetail(
                    grouped, stampStreamUrls(detail), album.name,
                )
            }
        }
        if (album.isPrivate) return grouped
        val found = withTimeoutOrNull(25_000) {
            runCatching {
                saavn.searchSongs("${album.name} ${album.language} songs", 50)
            }.getOrDefault(emptyList())
        } ?: emptyList()
        return SonoraLogic.mergeMovieDetail(
            grouped, stampStreamUrls(found), album.name,
        )
    }

    /**
     * Home "<Language> Movie Playlists". v1.1.2: Saavn playlists
     * lead (real movie-song playlists from JioSaavn's catalog);
     * Archive soundtrack items and Audius playlists fill the rest.
     * v1.1.18 (Workstream D): every query follows the Home
     * suggestion language (Telugu = the pre-v1.1.18 queries,
     * byte-identical).
     */
    suspend fun teluguMoviePlaylists(): List<AlbumInfo> = withContext(Dispatchers.IO) {
        if (settings.offlineOnly) return@withContext emptyList()
        val language = suggestionLanguage
        // v1.1.9: widened at the user's order — the Saavn side now
        // runs the broad multi-query fetch (SaavnSource.PLAYLIST_QUERIES),
        // Archive/Audius fill behind it, and the row surfaces up to
        // 30 cards (was 12). Content-dedupe by key AND by normalised
        // name: the same playlist surfaces under several phrasings
        // with different ids. Every source stays failure-isolated.
        val saavnList = if (settings.sourceSaavn) {
            runCatching {
                withTimeoutOrNull(30_000) { saavn.playlistsBroad(language) } ?: emptyList()
            }.getOrDefault(emptyList())
        } else emptyList()
        val archiveList = if (settings.sourceArchive) {
            runCatching {
                withTimeoutOrNull(40_000) {
                    archive.teluguMoviePlaylists(
                        SonoraLogic.archivePlaylistQuery(language),
                    )
                } ?: emptyList()
            }.getOrDefault(emptyList())
        } else emptyList()
        val audiusList = if (settings.sourceAudius) {
            runCatching {
                withTimeoutOrNull(25_000) { audius.getAlbums(language.queryTerm) }
                    ?: emptyList()
            }.getOrDefault(emptyList())
        } else emptyList()
        // Saavn leads (up to 22 slots), then Archive/Audius fill to 30.
        (saavnList.take(22) + archiveList.take(12) + audiusList)
            .distinctBy { it.key }
            .distinctBy { it.name.trim().lowercase() }
            .take(30)
    }

    /**
     * v1.1.10 (user order): Home "Playlists by Mood". One live
     * Saavn playlist search per mood query (SonoraLogic.MOODS),
     * fetched concurrently; each mood is failure-isolated (a dead
     * query yields an empty list for that mood only). Results are
     * deduped WITHIN each mood (by key and normalised name) and
     * ACROSS moods in MOODS order — a playlist belongs to the first
     * mood that claims it. Moods with no surviving playlists are
     * omitted from the map, so the UI never shows an empty mood.
     */
    suspend fun moodPlaylists(): Map<String, List<AlbumInfo>> = withContext(Dispatchers.IO) {
        if (settings.offlineOnly || !settings.sourceSaavn) return@withContext emptyMap()
        // v1.1.18 (D): every mood query is re-templated with the
        // suggestion language.
        val language = suggestionLanguage
        supervisorScope {
            val deferred = SonoraLogic.MOODS.map { mood ->
                async {
                    mood.key to runCatching {
                        withTimeoutOrNull(25_000) {
                            saavn.playlists(SonoraLogic.languageQuery(mood.query, language))
                        } ?: emptyList()
                    }.getOrDefault(emptyList())
                }
            }
            val seenKeys = HashSet<String>()
            val seenNames = HashSet<String>()
            val out = LinkedHashMap<String, List<AlbumInfo>>()
            for (d in deferred) {
                val (key, raw) = d.await()
                val within = raw
                    .distinctBy { it.key }
                    .distinctBy { it.name.trim().lowercase() }
                val fresh = within.filter {
                    it.key !in seenKeys &&
                        it.name.trim().lowercase() !in seenNames
                }
                fresh.forEach {
                    seenKeys += it.key
                    seenNames += it.name.trim().lowercase()
                }
                if (fresh.isNotEmpty()) out[key] = fresh
            }
            out
        }
    }

    /**
     * v1.1.11 (user order): the "All Playlists" browse categories —
     * gods, eras and types from [SonoraLogic.PLAYLIST_CATEGORIES]
     * (the mood group reuses [moodPlaylists]). Same discipline as
     * the moods: one live Saavn playlist search per category,
     * concurrent, failure-isolated per category, deduped WITHIN the
     * category by key + normalised name. Unlike the moods there is
     * NO cross-category dedupe — a playlist may legitimately sit in
     * both an era and a type. Categories with no surviving playlists
     * are omitted from the map, so no empty category ever renders.
     */
    suspend fun categoryPlaylists(): Map<String, List<AlbumInfo>> = withContext(Dispatchers.IO) {
        if (settings.offlineOnly || !settings.sourceSaavn) return@withContext emptyMap()
        // v1.1.18 (D): every category query is re-templated with
        // the suggestion language; categories that return zero for
        // the language are omitted below, as before.
        val language = suggestionLanguage
        supervisorScope {
            val deferred = SonoraLogic.PLAYLIST_CATEGORIES.map { category ->
                async {
                    category.key to runCatching {
                        withTimeoutOrNull(25_000) {
                            saavn.playlists(
                                SonoraLogic.languageQuery(category.query, language),
                            )
                        } ?: emptyList()
                    }.getOrDefault(emptyList())
                }
            }
            val out = LinkedHashMap<String, List<AlbumInfo>>()
            for (d in deferred) {
                val (key, raw) = d.await()
                val clean = SonoraLogic.dedupePlaylists(raw)
                if (clean.isNotEmpty()) out[key] = clean
            }
            out
        }
    }

    // v1.1.34: Search playback = tapped song + Trending loop
    // (SonoraLogic.searchPlayQueue, loop start index 1). The queue
    // is built SYNCHRONOUSLY from the loaded Home trending holder
    // when present; only a cold holder spends one trending fetch.
    // No search-context fallback exists anymore.

    /**
     * v1.1.9: the Home "<Language> Trending Songs" CAROUSEL feed —
     * up to ~50 songs (was the 20 of getTrending alone): the base
     * trending search merged with the first two trending chunks,
     * content-deduped. All three parts load concurrently and each
     * is failure-isolated; the See-all Trending screen keeps its
     * own full-depth chunk feed (trendingChunk) untouched.
     * v1.1.18 (D): the language is the Home suggestion language.
     */
    suspend fun trendingCarousel(
        sourceType: String,
        recentIds: Set<String> = emptySet(),
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        if (sourceType != SourceTypes.SAAVN) return@withContext trending(sourceType)
        if (settings.offlineOnly) return@withContext emptyList()
        // v1.1.18 (D): the carousel follows the suggestion language.
        // v1.1.32: rotated queries + seeded order rotation with
        // recently played demotion, so the sequence changes every
        // day and every pull-refresh instead of repeating forever.
        val language = suggestionLanguage
        val seed = trendingSeed()
        val rotation = (seed % 16).toInt()
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        supervisorScope {
            // v1.1.34: realtime chart hits first (editorial chart
            // playlists), strict freshness, rotation within fresh.
            val chart = async {
                runCatching {
                    withTimeoutOrNull(40_000) { saavn.chartTracks(language) }
                        ?: emptyList()
                }.getOrDefault(emptyList())
            }
            val base = async {
                runCatching {
                    withTimeoutOrNull(25_000) { saavn.trendingBase(language) } ?: emptyList()
                }.getOrDefault(emptyList())
            }
            val chunk0 = async {
                runCatching {
                    withTimeoutOrNull(40_000) {
                        saavn.trendingChunk(0, language, rotation)
                    } ?: emptyList()
                }.getOrDefault(emptyList())
            }
            val chartClean = SonoraLogic.cleanTrending(
                stampStreamUrls(chart.await()), seed, recentIds, year,
                fromChart = true,
            )
            if (chartClean.size >= 10) {
                DiagLog.log(
                    "repo",
                    "trending carousel source=chart playlists (${chartClean.size} fresh hits)",
                )
                return@supervisorScope chartClean.take(50)
            }
            DiagLog.log(
                "repo",
                "trending carousel source=latest queries fallback (chart=${chartClean.size})",
            )
            val fallbackRaw = stampStreamUrls(base.await() + chunk0.await())
            val fallbackClean = SonoraLogic.cleanTrending(
                fallbackRaw, seed, recentIds, year,
            )
            DiagLog.log(
                "repo",
                "trending fallback: ${fallbackRaw.size} fetched, " +
                    "${fallbackClean.size} after freshness+dedupe",
            )
            fallbackClean.take(50)
        }
    }
}

