package com.sonora.audio.remote

import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DtoMappers
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Internet Archive source (no API key).
 *
 * v1.1.1 search overhaul (Telugu/movie search returned nothing on slow
 * networks in v1.1.0):
 * - Title-first querying: movie soundtracks live in ONE Archive item
 *   whose title carries the movie name, so title:() matches are fetched
 *   first, then widened with full-text docs, then (only if both stages
 *   found zero documents) a loose OR keyword fallback.
 * - The metadata stage is bounded (6 items in flight) with one retry
 *   per item; failures are written to DiagLog with a reason instead of
 *   being silently dropped.
 * - Results are cached behind a Mutex: concurrent search/getAlbums/
 *   getArtists calls for the same query share ONE network pass (the
 *   v1.1.0 lastQuery race re-ran the whole search three times).
 * - Multi-song items are exposed as albums/playlists: [playlists] and
 *   [albumTracks] build one playable track per unique song.
 */
class ArchiveSource : MusicSource {
    override val sourceType: String = SourceTypes.ARCHIVE

    @Volatile override var lastError: String? = null
        private set

    /** v1.1.9 (AUDIT P1-4): written ONLY by [search] — see MusicSource. */
    @Volatile override var lastSearchError: String? = null
        private set

    private data class ItemInfo(
        val identifier: String,
        val title: String,
        val creator: String,
        val songCount: Int,
    )

    private val cacheMutex = Mutex()
    // v1.1.9 (AUDIT P1-4): the mutex no longer wraps the NETWORK
    // pass (a superseded search used to hold it and delay the new
    // query behind itself), so the caches are concurrent maps and
    // the lock guards only the search-cache read/write.
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, List<AudioTrack>>()
    private val itemCache = java.util.concurrent.ConcurrentHashMap<String, ItemInfo>()
    private val metadataCache = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()

    override suspend fun search(query: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        cacheMutex.withLock { searchCache[key] }?.let {
            lastSearchError = null
            return@withContext it
        }
        val results = runSearch(query.trim())
        val err = lastError
        if (err == null) {
            cacheMutex.withLock { searchCache[key] = results }
        }
        // v1.1.9: snapshot THIS call's outcome for search status lines.
        lastSearchError = err
        results
    }

    private suspend fun runSearch(query: String): List<AudioTrack> {
        // Stage 1: title matches (movie OSTs, named collections).
        val titleDocs = fetchDocs(SonoraLogic.archiveTitleQuery(query), limit = 20, sortByDownloads = false)
        // Stage 2: full-text widening when the title stage is thin.
        val fullDocs = if (titleDocs.size < 5) {
            fetchDocs(SonoraLogic.archiveFullTextQuery(query), limit = 20, sortByDownloads = false)
        } else emptyList()
        var docs = (titleDocs + fullDocs).distinctBy { it.first }
        // Stage 3: loose OR fallback only when nothing was found at all.
        if (SonoraLogic.archiveShouldFallback(docs.size)) {
            DiagLog.log("Archive", "strict search empty for '$query', trying keyword fallback")
            docs = fetchDocs(SonoraLogic.archiveFallbackQuery(query), limit = 20, sortByDownloads = true)
        }
        if (docs.isEmpty()) {
            DiagLog.log("Archive", "no documents for '$query'")
            return emptyList()
        }
        return mapDocsBounded(docs)
    }

    /** One advancedsearch call; returns (identifier, title, creator) triples. */
    private suspend fun fetchDocs(q: String, limit: Int, sortByDownloads: Boolean): List<Triple<String, String, String>> {
        val enc = URLEncoder.encode(q, "UTF-8")
        var url = "https://archive.org/advancedsearch.php?q=$enc" +
            "&fl[]=identifier&fl[]=title&fl[]=creator&rows=$limit&output=json"
        if (sortByDownloads) url += "&sort[]=downloads+desc"
        // v1.1.9: cancellable — superseded searches stop here.
        val (code, body) = Http.getWithCodeCancellable(url)
        if (code !in 200..299 || body == null) {
            lastError = "Archive search failed (HTTP $code)"
            DiagLog.log("Archive", "advancedsearch HTTP $code for query: $q")
            return emptyList()
        }
        lastError = null
        val docs = try {
            JSONObject(body).getJSONObject("response").getJSONArray("docs")
        } catch (e: Throwable) {
            lastError = "Archive search reply unreadable"
            DiagLog.log("Archive", "advancedsearch parse failed: ${e.message}")
            return emptyList()
        }
        val out = ArrayList<Triple<String, String, String>>()
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val id = d.optString("identifier")
            if (id.isBlank()) continue
            out += Triple(
                id,
                d.optString("title").ifBlank { id },
                d.optString("creator").ifBlank { "Internet Archive" },
            )
        }
        return out
    }

    /** Metadata mapping with bounded concurrency (6 in flight) — no burst drops. */
    private suspend fun mapDocsBounded(docs: List<Triple<String, String, String>>): List<AudioTrack> =
        coroutineScope {
            docs.chunked(6).flatMap { chunk ->
                chunk.map { (id, title, creator) ->
                    async { trackFromMetadata(id, title, creator) }
                }.awaitAll()
            }.filterNotNull()
        }

    private suspend fun trackFromMetadata(identifier: String, title: String, creator: String): AudioTrack? {
        val root = metadata(identifier) ?: run {
            // One retry on transport failure before giving up on the item.
            delay(300)
            metadata(identifier)
        } ?: run {
            DiagLog.log("Archive", "metadata fetch failed for $identifier")
            return null
        }
        val track = DtoMappers.archiveTrack(root, identifier, title, creator)
        if (track == null) {
            DiagLog.log("Archive", "item dropped $identifier: ${DtoMappers.archiveDropReason(root)}")
        } else {
            itemCache[identifier] = ItemInfo(
                identifier = identifier,
                title = title,
                creator = creator,
                songCount = DtoMappers.archiveSongCount(root),
            )
        }
        return track
    }

    private suspend fun metadata(identifier: String): JSONObject? {
        metadataCache[identifier]?.let { return it }
        val body = Http.getCancellable("https://archive.org/metadata/$identifier") ?: return null
        val root = try { JSONObject(body) } catch (_: Throwable) { return null }
        metadataCache[identifier] = root
        return root
    }

    /** Home carousel: most-downloaded public-domain classics. */
    override suspend fun getTrending(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val docs = fetchDocs(
            "mediatype:audio AND subject:(classical) AND -subject:(podcast)",
            limit = 10, sortByDownloads = true,
        )
        mapDocsBounded(docs)
    }

    override suspend fun getTrack(id: String): AudioTrack? = withContext(Dispatchers.IO) {
        val identifier = id.removePrefix("archive_")
        trackFromMetadata(identifier, identifier, "Internet Archive")
    }

    override fun getStreamUrl(track: AudioTrack): String = track.mediaUri

    /** Item-level albums derived from the (cached) search — no extra network pass. */
    override suspend fun getAlbums(query: String): List<AlbumInfo> =
        search(query).map {
            AlbumInfo(
                key = "archive_album_" + it.id, name = it.title, artist = it.artist,
                artworkUri = it.artworkUri, trackCount = 1, sourceType = SourceTypes.ARCHIVE,
            )
        }

    override suspend fun getArtists(query: String): List<ArtistInfo> =
        search(query).map {
            ArtistInfo(
                key = "archive_artist_" + it.artist.lowercase(), name = it.artist,
                artworkUri = it.artworkUri, trackCount = 1, sourceType = SourceTypes.ARCHIVE,
            )
        }.distinctBy { it.key }

    // ---------- v1.1.1: multi-song items as albums / playlists ----------

    /** Playlists among the items a search surfaced (>= 3 unique songs each). */
    suspend fun playlists(query: String): List<AlbumInfo> {
        val tracks = search(query) // populates itemCache via the shared network pass
        val out = ArrayList<AlbumInfo>()
        for (track in tracks) {
            val info = itemCache[track.id.removePrefix("archive_")] ?: continue
            if (!SonoraLogic.isPlaylistSongCount(info.songCount)) continue
            out += AlbumInfo(
                key = "archive_playlist_" + info.identifier,
                name = info.title,
                artist = info.creator,
                artworkUri = "https://archive.org/services/img/" + info.identifier,
                trackCount = info.songCount,
                sourceType = SourceTypes.ARCHIVE,
            )
        }
        return out
    }

    /** All songs of one Archive item as playable tracks (album detail). */
    suspend fun albumTracks(identifier: String): List<AudioTrack> = withContext(Dispatchers.IO) {
        val root = metadata(identifier) ?: return@withContext emptyList()
        val info = itemCache[identifier]
        DtoMappers.archiveAlbumTracks(
            root, identifier,
            info?.title ?: identifier,
            info?.creator ?: "Internet Archive",
        )
    }

    /**
     * Home section: movie soundtrack playlists, most downloaded
     * first. v1.1.18 (Workstream D): the Archive query follows the
     * Home suggestion language; the default is the Telugu query
     * (the pre-v1.1.18 behaviour, byte-identical).
     */
    suspend fun teluguMoviePlaylists(
        archiveQuery: String = SonoraLogic.TELUGU_PLAYLIST_QUERY,
    ): List<AlbumInfo> = withContext(Dispatchers.IO) {
        // v1.1.9: no mutex across the network pass (see search()).
        val docs = fetchDocs(archiveQuery, limit = 15, sortByDownloads = true)
        mapDocsBounded(docs)
        val out = ArrayList<AlbumInfo>()
        for ((id, title, creator) in docs) {
            val info = itemCache[id] ?: continue
            if (!SonoraLogic.isPlaylistSongCount(info.songCount)) continue
            out += AlbumInfo(
                key = "archive_playlist_$id",
                name = title,
                artist = creator,
                artworkUri = "https://archive.org/services/img/$id",
                trackCount = info.songCount,
                sourceType = SourceTypes.ARCHIVE,
            )
        }
        out
    }
}
