package com.sonora.audio.remote

import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DtoMappers
import com.sonora.audio.data.SettingsStore
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * JioSaavn source (v1.1.2) — the catalog that actually carries Telugu
 * film music. Backed by UNOFFICIAL public API mirrors of the
 * saavn.dev API; mirrors differ per network and die without warning,
 * so every request fails over across the mirror list and the last
 * working mirror is remembered (memory + settings, like Audius
 * hosts). Live-verified 23 Nov 2026: saavn.sumit.co and
 * saavn.vercel.app both answer fully from this network (identical
 * API); saavn.dev returns empty bodies here but is kept as a
 * fallback for other networks.
 *
 * Shape notes (verified live): song objects carry downloadUrl[]
 * (12..320kbps) and image[] directly in search results, so stream
 * URLs resolve at map time — no lazy per-track fetch. Detail routes
 * differ per mirror family: sumit.co wants /api/albums?id= and
 * /api/playlists?id=, saavn.dev wants /api/albums/{id}; both
 * variants are tried. Streams come from JioSaavn's CDN
 * (aac.saavncdn.com) and honour Range requests (206 verified).
 */
class SaavnSource(private val settings: SettingsStore) : MusicSource {
    override val sourceType: String = SourceTypes.SAAVN

    @Volatile override var lastError: String? = null
        private set

    /** v1.1.9 (AUDIT P1-4): written ONLY by [search] — see MusicSource. */
    @Volatile override var lastSearchError: String? = null
        private set

    @Volatile private var workingMirror: String? = null

    companion object {
        val MIRRORS: List<String> = listOf(
            "https://saavn.sumit.co",
            "https://saavn.vercel.app",
            "https://saavn.dev",
        )

        const val TRENDING_PER_CHUNK = 2
        // v1.1.18 (Workstream D): the canonical query lists moved
        // to SonoraLogic (unit-tested templating); these stay as
        // aliases so existing references keep working. Per-language
        // sets come from SonoraLogic.trendingQueriesFor /
        // playlistQueriesFor.
        val TRENDING_QUERIES: List<String> get() = SonoraLogic.TRENDING_QUERIES
        val TRENDING_CHUNKS: Int =
            (TRENDING_QUERIES.size + TRENDING_PER_CHUNK - 1) / TRENDING_PER_CHUNK

        /** v1.1.9: the broadened Home playlist query set (SonoraLogic.PLAYLIST_QUERIES). */
        val PLAYLIST_QUERIES: List<String> get() = SonoraLogic.PLAYLIST_QUERIES
    }

    private fun enc(q: String): String = URLEncoder.encode(q.trim(), "UTF-8")

    /**
     * GET one of [paths] (endpoint variants) across the mirrors in
     * failover order. A response counts only when it is HTTP 2xx with
     * a non-blank body carrying "success":true — a dead mirror's
     * empty body or a wrong-variant's "route not found" both fail
     * over instead of surfacing as empty results.
     */
    private suspend fun getJson(vararg paths: String): JSONObject? {
        val order = SonoraLogic.orderMirrors(
            MIRRORS, workingMirror ?: settings.saavnMirror,
        )
        for (path in paths) {
            for (mirror in order) {
                // v1.1.9: cancellable — a superseded search's
                // failover stops here instead of running on.
                val (code, body) = Http.getWithCodeCancellable(mirror + path)
                if (SonoraLogic.saavnResponseUsable(code, body)) {
                    if (workingMirror != mirror) {
                        workingMirror = mirror
                        settings.saavnMirror = mirror
                    }
                    lastError = null
                    return try { JSONObject(body!!) } catch (_: Throwable) { null }
                }
                DiagLog.log("saavn", "mirror $mirror failed $path (HTTP $code)")
            }
        }
        lastError = "Online: connection failed"
        DiagLog.log("saavn", "all mirrors failed for ${paths.firstOrNull()}")
        return null
    }

    /**
     * v1.1.3 (item 9 escalation): DETAIL fetch with strict
     * acceptance. Plain [getJson] accepts the first success:true
     * response — but the mirrors provably differ per playlist
     * (live check 23 Nov 2026: "Janapadam DJ" returns 36 songs on
     * sumit, 49 on vercel), so a mirror that answers success:true
     * with an EMPTY songs array would end the fetch with 0 tracks.
     * This variant keeps trying every mirror × route variant until
     * one returns a usable response WITH a non-empty songs array;
     * only then is the result accepted. Falls back to the first
     * usable (empty) response so the caller can log the honest
     * empty, or null when nothing was usable at all.
     */
    private suspend fun getJsonWithSongs(vararg paths: String): JSONObject? {
        val order = SonoraLogic.orderMirrors(
            MIRRORS, workingMirror ?: settings.saavnMirror,
        )
        var firstUsable: JSONObject? = null
        for (path in paths) {
            for (mirror in order) {
                val (code, body) = Http.getWithCodeCancellable(mirror + path)
                if (SonoraLogic.saavnResponseUsable(code, body)) {
                    val root = try { JSONObject(body!!) } catch (_: Throwable) { null }
                    if (root != null) {
                        if (firstUsable == null) firstUsable = root
                        if (DtoMappers.saavnDetailSongs(root).isNotEmpty()) {
                            if (workingMirror != mirror) {
                                workingMirror = mirror
                                settings.saavnMirror = mirror
                            }
                            lastError = null
                            return root
                        }
                        DiagLog.log("saavn", "mirror $mirror answered $path with 0 songs — trying next")
                    }
                } else {
                    DiagLog.log("saavn", "mirror $mirror failed $path (HTTP $code)")
                }
            }
        }
        if (firstUsable != null) {
            DiagLog.log("saavn", "detail: every mirror returned 0 songs for ${paths.firstOrNull()}")
        } else {
            lastError = "Online: connection failed"
            DiagLog.log("saavn", "detail: all mirrors failed for ${paths.firstOrNull()}")
        }
        return firstUsable
    }

    private fun resultsArray(root: JSONObject?): JSONArray? =
        root?.optJSONObject("data")?.optJSONArray("results")

    private fun jsonObjects(arr: JSONArray?): List<JSONObject> {
        if (arr == null) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out += it }
        return out
    }

    override suspend fun search(query: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val root = getJson("/api/search/songs?query=${enc(query)}&page=0&limit=20")
        val items = jsonObjects(resultsArray(root))
        if (root != null && items.isEmpty()) lastError = null // answered, just no hits
        // v1.1.9: snapshot THIS call's outcome for search status lines.
        lastSearchError = lastError
        DtoMappers.saavnTracks(items, preferTelugu = query.contains("telugu", ignoreCase = true))
    }

    /**
     * Trending: the mirrors expose no dedicated charts route, so
     * this is the relevance-ranked "<language>" song search — live
     * probes show it leads with current high-play-count hits
     * (2025/2026 releases, millions of plays), which is what a
     * trending rail needs. That language's results are pinned
     * first. v1.1.18 (Workstream D): the language is a parameter;
     * the interface default stays Telugu (the pre-v1.1.18 feed).
     */
    override suspend fun getTrending(): List<AudioTrack> =
        trendingBase(SonoraLogic.DEFAULT_SUGGESTION_LANGUAGE)

    /** The base trending search for [language] (limit 20). */
    suspend fun trendingBase(
        language: SonoraLogic.SuggestionLanguage,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        // v1.1.33: latest-songs base query; the bare language term
        // ranked all-time hits and filled trending with old songs.
        val root = getJson(
            "/api/search/songs?query=${enc(language.queryTerm + " latest songs")}&page=0&limit=20",
        )
        DtoMappers.saavnTracks(
            jsonObjects(resultsArray(root)),
            preferTelugu = true, preferLanguage = language.queryTerm,
        )
    }

    /**
     * v1.1.3 (item 17): the deep trending feed. The mirrors IGNORE
     * the `page` parameter (verified live 23 Nov 2026: page 1 returns
     * page 0 verbatim) and cap one search at ~40 songs — but distinct
     * query phrasings return distinct ranked sets. The feed therefore
     * paginates by QUERY CHUNKS: chunk N runs the next
     * [TRENDING_PER_CHUNK] queries at limit=50 and the caller merges
     * with dedupe. Live sweep of this exact list (23 Nov 2026):
     * 601 unique songs before the list was exhausted.
     * v1.1.18: [language] re-aims the chunk's queries (default
     * Telugu — the Search context queue keeps calling it that way).
     */
    suspend fun trendingChunk(
        chunkIndex: Int,
        language: SonoraLogic.SuggestionLanguage = SonoraLogic.DEFAULT_SUGGESTION_LANGUAGE,
        rotation: Int = 0,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        // v1.1.32: rotated query order + live years, so the feed
        // does not return the identical sequence every day.
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val queries = SonoraLogic.trendingQueriesFor(language, rotation, year)
        val from = chunkIndex * TRENDING_PER_CHUNK
        if (from >= queries.size) return@withContext emptyList()
        val out = ArrayList<AudioTrack>()
        for (q in queries.subList(from, minOf(from + TRENDING_PER_CHUNK, queries.size))) {
            val root = getJson("/api/search/songs?query=${enc(q)}&page=0&limit=50")
            out += DtoMappers.saavnTracks(
                jsonObjects(resultsArray(root)),
                preferTelugu = true, preferLanguage = language.queryTerm,
            )
        }
        out
    }

    override suspend fun getTrack(id: String): AudioTrack? = withContext(Dispatchers.IO) {
        val raw = id.removePrefix("saavn_")
        val root = getJson("/api/songs/$raw", "/api/songs?id=$raw")
        val data = root?.optJSONArray("data")
        val first = if (data != null && data.length() > 0) data.optJSONObject(0) else null
        first?.let { DtoMappers.saavnTrack(it) }
    }

    override fun getStreamUrl(track: AudioTrack): String = track.mediaUri

    override suspend fun getAlbums(query: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        val root = getJson("/api/search/albums?query=${enc(query)}&page=0&limit=20")
        jsonObjects(resultsArray(root)).mapNotNull { DtoMappers.saavnAlbum(it) }
    }

    /** Playlist search — drives the Home Telugu playlists row and Search album cards. */
    suspend fun playlists(query: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        val root = getJson("/api/search/playlists?query=${enc(query)}&page=0&limit=20")
        jsonObjects(resultsArray(root)).mapNotNull { DtoMappers.saavnPlaylist(it) }
    }

    /**
     * v1.1.9: the broad Home playlist fetch — every PLAYLIST_QUERIES
     * phrasing concurrently, each failure-isolated (a dead mirror or
     * a failed phrasing contributes nothing, never stalls the row),
     * merged in query order and deduped by playlist key.
     */
    suspend fun playlistsBroad(
        language: SonoraLogic.SuggestionLanguage = SonoraLogic.DEFAULT_SUGGESTION_LANGUAGE,
    ): List<AlbumInfo> = withContext(Dispatchers.IO) {
        coroutineScope {
            val perQuery = SonoraLogic.playlistQueriesFor(language).map { q ->
                async {
                    runCatching { playlists(q) }.getOrDefault(emptyList())
                }
            }.awaitAll()
            perQuery.flatten().distinctBy { it.key }
        }
    }

    /** Real song count from album detail (songs array / count fields). */
    suspend fun albumSongCount(rawId: String): Int = withContext(Dispatchers.IO) {
        val root = getJson("/api/albums?id=$rawId", "/api/albums/$rawId")
            ?: return@withContext 0
        val songs = DtoMappers.saavnDetailSongs(root)
        if (songs.isNotEmpty()) return@withContext songs.size
        val data = root.optJSONObject("data")
        if (data != null) DtoMappers.saavnSongCount(data) else 0
    }

    /** Song search with explicit limit (Movies song-first fetch). */
    suspend fun searchSongs(query: String, limit: Int = 50): List<AudioTrack> =
        withContext(Dispatchers.IO) {
            val root = getJson(
                "/api/search/songs?query=${enc(query)}&page=0&limit=$limit",
            )
            DtoMappers.saavnTracks(jsonObjects(resultsArray(root)), preferTelugu = true)
        }

    /**
     * v1.1.36: Movies song-first fetch. Chart songs + latest/new/
     * trending/top/movie/private song queries concurrently, each
     * failure-isolated. Grouping/classification is
     * SonoraLogic.groupMovieSongs — album search is NOT used, it
     * returns single-song albums named after the song.
     */
    suspend fun movieSongs(
        language: SonoraLogic.SuggestionLanguage,
        currentYear: Int,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        coroutineScope {
            val chart = async {
                runCatching { chartTracks(language) }.getOrDefault(emptyList())
            }
            val perQuery = SonoraLogic.movieSongQueriesFor(language, currentYear)
                .map { q ->
                    async {
                        runCatching { searchSongs(q, 50) }
                            .getOrDefault(emptyList())
                    }
                }.awaitAll()
            val all = chart.await() + perQuery.flatten()
            DiagLog.log("saavn", "movieSongs: ${all.size} songs fetched")
            all
        }
    }

    /**
     * v1.1.34: realtime chart hits. The mirrors expose no charts
     * route (songs/search/albums/artists/playlists only), so the
     * chart source is the catalog's own editorial chart playlists:
     * playlist search for top/chart phrasings, keep chart-named
     * playlists (SonoraLogic.isChartPlaylistName), fetch their
     * songs in chart order. Failure-isolated per playlist.
     */
    suspend fun chartTracks(
        language: SonoraLogic.SuggestionLanguage,
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        coroutineScope {
            val found = SonoraLogic.chartQueriesFor(language).map { q ->
                async { runCatching { playlists(q) }.getOrDefault(emptyList()) }
            }.awaitAll().flatten()
                .filter { SonoraLogic.isChartPlaylistName(it.name) }
                .distinctBy { it.key }
                .take(3)
            if (found.isEmpty()) return@coroutineScope emptyList()
            DiagLog.log(
                "saavn",
                "chart playlists: " + found.joinToString { it.name },
            )
            found.map { playlist ->
                async {
                    runCatching {
                        playlistTracks(playlist.key.removePrefix("saavn_playlist_"))
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    override suspend fun getArtists(query: String): List<ArtistInfo> = withContext(Dispatchers.IO) {
        val root = getJson("/api/search/artists?query=${enc(query)}&page=0&limit=20")
        val fromApi = jsonObjects(resultsArray(root)).mapNotNull { DtoMappers.saavnArtist(it) }
        if (fromApi.isNotEmpty()) return@withContext fromApi
        // Fallback: derive from song results (same trick as Archive).
        search(query).groupBy { it.artist.lowercase() }.values.map { group ->
            val first = group.first()
            ArtistInfo(
                key = "saavn_artist_" + first.artist.lowercase(), name = first.artist,
                artworkUri = first.artworkUri, trackCount = group.size,
                sourceType = SourceTypes.SAAVN,
            )
        }
    }

    /** Full song list behind a saavn_album_* card. */
    suspend fun albumTracks(rawId: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val root = getJsonWithSongs("/api/albums?id=$rawId", "/api/albums/$rawId")
        val songs = DtoMappers.saavnDetailSongs(root)
        if (root != null && songs.isEmpty()) {
            DiagLog.log("saavn", "album $rawId: usable response but no songs in any known shape")
        }
        DtoMappers.saavnTracks(songs, preferTelugu = false)
    }

    /**
     * Full song list behind a saavn_playlist_* card.
     *
     * v1.1.11 (user order — "utmost songs in that category"): the
     * old single fetch asked for limit=100, but the mirrors cap one
     * response at 50 songs, so any playlist longer than 50 was
     * silently truncated. The endpoint paginates with a 1-based
     * `page` parameter (page 0 ≡ page 1; verified live 24 Nov 2026
     * on both working mirrors), so this now follows pages of
     * [SonoraLogic.PLAYLIST_PAGE_SIZE] until a short page ends the
     * list or the [SonoraLogic.PLAYLIST_MAX_SONGS] hard cap binds.
     * Page 1 keeps the strict non-empty acceptance of
     * [getJsonWithSongs]; later pages accept the first usable
     * response (an empty page is the legitimate end signal), and a
     * page no mirror can serve keeps everything loaded so far with
     * a Diagnostics note — never a total loss. Songs are deduped
     * by id across pages before mapping (pages must not overlap,
     * but a shifting list cannot duplicate a row either).
     */
    suspend fun playlistTracks(rawId: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val pageSize = SonoraLogic.PLAYLIST_PAGE_SIZE
        val first = getJsonWithSongs(
            "/api/playlists?id=$rawId&limit=$pageSize&page=1",
            "/api/playlists/$rawId?limit=$pageSize&page=1",
        )
        if (first == null) {
            DiagLog.log("saavn", "playlist $rawId: no usable response from any mirror")
            return@withContext emptyList()
        }
        val all = ArrayList<JSONObject>()
        val seenIds = HashSet<String>()
        fun absorb(root: JSONObject?): Int {
            val songs = DtoMappers.saavnDetailSongs(root)
            for (song in songs) {
                val id = song.optString("id")
                if (id.isEmpty() || seenIds.add(id)) all += song
            }
            return songs.size
        }
        var lastPageCount = absorb(first)
        if (lastPageCount == 0) {
            DiagLog.log("saavn", "playlist $rawId: usable response but no songs in any known shape")
            return@withContext emptyList()
        }
        var page = 2
        while (SonoraLogic.shouldFetchNextPlaylistPage(all.size, lastPageCount)) {
            val root = getJson("/api/playlists?id=$rawId&limit=$pageSize&page=$page")
            if (root == null) {
                DiagLog.log(
                    "saavn",
                    "playlist $rawId: page $page unreachable — keeping ${all.size} songs",
                )
                break
            }
            lastPageCount = absorb(root)
            if (lastPageCount == 0) break
            page++
        }
        if (all.size >= SonoraLogic.PLAYLIST_MAX_SONGS) {
            DiagLog.log(
                "saavn",
                "playlist $rawId: hard cap of ${SonoraLogic.PLAYLIST_MAX_SONGS} songs reached",
            )
        }
        DtoMappers.saavnTracks(all, preferTelugu = false)
    }
}
