package com.sonora.audio.remote

import com.sonora.audio.BuildConstants
import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.HostLatency
import com.sonora.audio.data.SettingsStore
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Audius source with dynamic discovery-host selection: hosts come from
 * https://api.audius.co, each candidate is timed once, the fastest
 * healthy host is cached (memory + settings), and any timeout or 5xx
 * fails over to the next host in [SonoraLogic.orderHosts] order.
 */
class AudiusSource(private val settings: SettingsStore) : MusicSource {
    override val sourceType: String = SourceTypes.AUDIUS

    @Volatile override var lastError: String? = null
        private set

    /** v1.1.9 (AUDIT P1-4): written ONLY by [search] — see MusicSource. */
    @Volatile override var lastSearchError: String? = null
        private set

    @Volatile private var cachedHost: String? = null
    @Volatile private var candidates: List<String> = emptyList()
    private val measured = ArrayList<HostLatency>()

    private fun appName(): String = BuildConstants.AUDIUS_APP_NAME

    /** Fetches (and caches) the discovery host list from api.audius.co. */
    private suspend fun discoverHosts(): List<String> {
        if (candidates.isNotEmpty()) return candidates
        val body = Http.getCancellable("https://api.audius.co") ?: return emptyList()
        val out = ArrayList<String>()
        try {
            val arr = JSONObject(body).getJSONArray("data")
            for (i in 0 until arr.length()) {
                val h = arr.optString(i).trimEnd('/')
                if (h.startsWith("https://")) out += h
            }
        } catch (_: Throwable) {
            return emptyList()
        }
        candidates = out
        return out
    }

    private val hostMutex = kotlinx.coroutines.sync.Mutex()

    /** Times up to [maxProbe] hosts and caches the fastest healthy one. */
    private suspend fun pickHost(): String? {
        cachedHost?.let { return it }
        settings.audiusHost?.let { cachedHost = it; return it }
        return hostMutex.withLock {
            cachedHost?.let { return@withLock it }
            settings.audiusHost?.let { cachedHost = it; return@withLock it }
            val hosts = discoverHosts()
            if (hosts.isEmpty()) return@withLock null
            val probe = hosts.take(5)
            for (host in probe) {
                val start = System.nanoTime()
                val (code, _) = Http.getWithCodeCancellable("$host/v1/tracks/trending?limit=1&app_name=${appName()}")
                val ms = (System.nanoTime() - start) / 1_000_000
                synchronized(measured) { measured += HostLatency(host, ms, code in 200..299) }
            }
            val ordered = SonoraLogic.orderHosts(hosts, synchronized(measured) { measured.toList() })
            val best = ordered.firstOrNull { h -> synchronized(measured) { measured.any { it.host == h && it.ok } } }
                ?: ordered.firstOrNull()
            if (best != null) {
                cachedHost = best
                settings.audiusHost = best
            }
            best
        }
    }

    /**
     * GET with failover: tries hosts in measured order until one returns
     * 2xx; timeouts (-1) and 5xx move to the next host (spec rule).
     */
    private suspend fun getJson(path: String): JSONObject? {
        var host = pickHost() ?: run {
            lastError = "Audius: no discovery host reachable"
            com.sonora.audio.data.DiagLog.log("Audius", "host discovery failed")
            return null
        }
        val tried = HashSet<String>()
        repeat(4) {
            if (host.isBlank() || !tried.add(host)) return@repeat
            // v1.1.9: cancellable — superseded searches stop here.
            val (code, body) = Http.getWithCodeCancellable("$host$path")
            if (code in 200..299 && body != null) {
                lastError = null
                return try { JSONObject(body) } catch (_: Throwable) { null }
            }
            if (SonoraLogic.isFailoverStatus(code)) {
                synchronized(measured) {
                    measured.removeAll { it.host == host }
                    measured += HostLatency(host, Long.MAX_VALUE, false)
                }
                val ordered = SonoraLogic.orderHosts(discoverHosts(), synchronized(measured) { measured.toList() })
                val next = ordered.firstOrNull { it !in tried }
                if (next != null) {
                    host = next
                    cachedHost = next
                    settings.audiusHost = next
                }
            } else {
                lastError = "Audius request failed (HTTP $code)"
                return null // 4xx etc: not a host problem
            }
        }
        lastError = "Audius: all hosts failed"
        com.sonora.audio.data.DiagLog.log("Audius", "all hosts failed for $path")
        return null
    }

    private fun mapTrack(j: JSONObject): AudioTrack? {
        val host = cachedHost ?: settings.audiusHost ?: "https://discoveryprovider.audius.co"
        return com.sonora.audio.data.DtoMappers.audiusTrack(j, host, appName())
    }

    private fun mapTracks(root: JSONObject?): List<AudioTrack> {
        val arr = root?.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<AudioTrack>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { mapTrack(it)?.let { t -> out += t } }
        }
        return out
    }

    override suspend fun search(query: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val hits = mapTracks(getJson("/v1/tracks/search?query=$q&limit=20&app_name=${appName()}"))
        if (hits.isNotEmpty()) {
            lastSearchError = lastError // v1.1.9: snapshot for search status lines
            return@withContext hits
        }
        // v1.1.1 keyword fallback: a multi-word query that finds nothing
        // retries with its longest single word before giving up.
        val words = SonoraLogic.queryWords(query)
        if (words.size > 1) {
            val keyword = words.maxByOrNull { it.length }
            if (keyword != null) {
                com.sonora.audio.data.DiagLog.log("Audius", "search '$query' empty, retrying keyword '$keyword'")
                val kw = URLEncoder.encode(keyword, "UTF-8")
                val kwHits = mapTracks(getJson("/v1/tracks/search?query=$kw&limit=20&app_name=${appName()}"))
                lastSearchError = lastError
                return@withContext kwHits
            }
        }
        lastSearchError = lastError
        hits
    }

    /** v1.1.1: tracks of one Audius playlist (playlist detail screen). */
    suspend fun playlistTracks(playlistId: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val root = getJson("/v1/playlists/$playlistId?app_name=${appName()}") ?: return@withContext emptyList()
        val data = root.optJSONArray("data") ?: return@withContext emptyList()
        val playlist = data.optJSONObject(0) ?: return@withContext emptyList()
        val contents = playlist.optJSONArray("playlist_contents") ?: return@withContext emptyList()
        val ids = (0 until minOf(contents.length(), 30)).mapNotNull { i ->
            contents.optJSONObject(i)?.optString("track_id")?.takeIf { it.isNotBlank() }
        }
        supervisorScope {
            ids.map { trackId ->
                async {
                    val trackRoot = getJson("/v1/tracks/$trackId?app_name=${appName()}")
                    trackRoot?.optJSONObject("data")?.let { mapTrack(it) }
                }
            }.mapNotNull { it.await() }
        }
    }

    override suspend fun getTrending(): List<AudioTrack> = withContext(Dispatchers.IO) {
        // Note: genre=all returns an empty list from the live API
        // (verified by curl smoke test, 22 Nov 2026) — omit genre.
        mapTracks(getJson("/v1/tracks/trending?limit=20&app_name=${appName()}"))
    }

    override suspend fun getTrack(id: String): AudioTrack? = withContext(Dispatchers.IO) {
        val raw = id.removePrefix("audius_")
        val root = getJson("/v1/tracks/$raw?app_name=${appName()}")
        root?.optJSONObject("data")?.let { mapTrack(it) }
    }

    override fun getStreamUrl(track: AudioTrack): String = track.mediaUri

    override suspend fun getAlbums(query: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val root = getJson("/v1/playlists/search?query=$q&limit=10&app_name=${appName()}")
        val arr = root?.optJSONArray("data") ?: return@withContext emptyList()
        val out = ArrayList<AlbumInfo>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val user = p.optJSONObject("user")
            val artwork = p.optJSONObject("artwork")
            out += AlbumInfo(
                // These ARE playlists (/v1/playlists/search) — keyed as
                // such since v1.1.3 so Search can split Albums/Playlists.
                key = "audius_playlist_" + p.optString("id"),
                name = p.optString("playlist_name").ifBlank { "Playlist" },
                artist = user?.optString("name") ?: "",
                artworkUri = artwork?.optString("480x480")?.ifBlank { null },
                trackCount = p.optInt("total_play_count", 0).let { 0 } + p.optInt("track_count", 0),
                sourceType = SourceTypes.AUDIUS,
            )
        }
        out
    }

    override suspend fun getArtists(query: String): List<ArtistInfo> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val root = getJson("/v1/users/search?query=$q&limit=10&app_name=${appName()}")
        val arr = root?.optJSONArray("data") ?: return@withContext emptyList()
        val out = ArrayList<ArtistInfo>()
        for (i in 0 until arr.length()) {
            val u = arr.optJSONObject(i) ?: continue
            val pic = u.optJSONObject("profile_picture")
            out += ArtistInfo(
                key = "audius_artist_" + u.optString("id"),
                name = u.optString("name").ifBlank { u.optString("handle") },
                artworkUri = pic?.optString("480x480")?.ifBlank { null }
                    ?: pic?.optString("150x150")?.ifBlank { null },
                trackCount = u.optInt("track_count", 0),
                sourceType = SourceTypes.AUDIUS,
            )
        }
        out
    }
}
