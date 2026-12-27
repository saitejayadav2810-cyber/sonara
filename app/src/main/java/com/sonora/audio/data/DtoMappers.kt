package com.sonora.audio.data

import org.json.JSONObject

/**
 * Pure DTO -> domain mappers for the remote catalogs (Phase 5).
 * Kept free of Android/network dependencies so the mapping rules are
 * unit-testable on the JVM; the source classes fetch JSON and delegate
 * here.
 */
object DtoMappers {

    /** v1.1.31 data saver: cap stream quality at 96 kbps. */
    @Volatile var dataSaver: Boolean = false

    /** Audius /v1/tracks item -> unified Track. [streamHost] builds the stream URL. */
    fun audiusTrack(j: JSONObject, streamHost: String, appName: String): AudioTrack? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        val user = j.optJSONObject("user")
        val artwork = j.optJSONObject("artwork")
        val art = artwork?.optString("480x480")?.ifBlank { null }
            ?: artwork?.optString("150x150")?.ifBlank { null }
        return AudioTrack(
            id = "audius_$id",
            sourceType = SourceTypes.AUDIUS,
            title = j.optString("title").ifBlank { "Untitled" },
            artist = user?.optString("name")?.ifBlank { "Audius Artist" } ?: "Audius Artist",
            album = j.optString("genre").ifBlank { "Audius" },
            durationMs = j.optLong("duration") * 1000L,
            mediaUri = "$streamHost/v1/tracks/$id/stream?app_name=$appName",
            artworkUri = art,
            attribution = "Audius — " + (user?.optString("name") ?: ""),
            isCacheable = j.optBoolean("is_downloadable", false),
            folderPath = "audius.co",
        )
    }

    /** Jamendo /v3.0/tracks item -> unified Track. */
    fun jamendoTrack(j: JSONObject): AudioTrack? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        return AudioTrack(
            id = "jamendo_$id",
            sourceType = SourceTypes.JAMENDO,
            title = j.optString("name").ifBlank { "Untitled" },
            artist = j.optString("artist_name").ifBlank { "Jamendo Artist" },
            album = j.optString("album_name").ifBlank { "Jamendo" },
            durationMs = j.optLong("duration") * 1000L,
            mediaUri = j.optString("audio"),
            artworkUri = j.optString("image").ifBlank { null },
            attribution = "Jamendo — " + j.optString("artist_name"),
            // Offline caching (Phase 7) must respect this flag.
            isCacheable = j.optBoolean("audiodownload_allowed", false),
            folderPath = "jamendo.com",
        )
    }

    /**
     * Internet Archive /metadata/{id} document -> unified Track.
     * Picks the highest-quality audio file (FLAC > MP3 > OGG via
     * [SonoraLogic.selectBestArchiveFile]) and builds the encoded
     * archive.org/download stream URL.
     */
    fun archiveTrack(
        root: JSONObject,
        identifier: String,
        fallbackTitle: String,
        fallbackCreator: String,
    ): AudioTrack? {
        if (root.optJSONArray("files") == null) return null
        val files = archiveFiles(root)
        val best = SonoraLogic.selectBestArchiveFile(files) ?: return null
        val meta = root.optJSONObject("metadata")
        val realTitle = meta?.optString("title")?.ifBlank { null } ?: fallbackTitle
        val realCreator = meta?.optString("creator")?.ifBlank { null } ?: fallbackCreator
        return AudioTrack(
            id = "archive_$identifier",
            sourceType = SourceTypes.ARCHIVE,
            title = realTitle,
            artist = realCreator,
            album = "Internet Archive",
            durationMs = (best.lengthSec * 1000).toLong(),
            mediaUri = SonoraLogic.archiveStreamUrl(identifier, best.name),
            artworkUri = "https://archive.org/services/img/$identifier",
            mimeType = when (SonoraLogic.archiveFormatRank(best.format)) {
                0 -> "audio/flac"; 1 -> "audio/mpeg"; 2 -> "audio/ogg"; else -> null
            },
            // v1.1.3: real values only when the metadata states them.
            sampleRateHz = best.sampleRateHz,
            bitDepth = best.bitDepth,
            attribution = "Internet Archive — $identifier",
            isCacheable = true,
            // v1.1.3 (item 18): matches the AlbumInfo key ArchiveSource
            // derives from this track ("archive_album_" + track.id).
            albumKey = "archive_album_archive_$identifier",
            folderPath = "archive.org/$identifier",
        )
    }

    /** Parses the "files" array of an Archive metadata document. */
    fun archiveFiles(root: JSONObject): List<ArchiveFile> {
        val filesJson = root.optJSONArray("files") ?: return emptyList()
        val files = ArrayList<ArchiveFile>()
        for (i in 0 until filesJson.length()) {
            val f = filesJson.optJSONObject(i) ?: continue
            val name = f.optString("name")
            if (name.isBlank()) continue
            files += ArchiveFile(
                name = name,
                format = f.optString("format"),
                sizeBytes = f.optString("size").toLongOrNull() ?: 0L,
                lengthSec = f.optString("length").toDoubleOrNull() ?: 0.0,
                original = f.optString("original"),
                fileTitle = f.optString("title"),
                // Rare but real: some Archive metadata entries state
                // these explicitly. Absent = 0 = unknown, never guessed.
                sampleRateHz = f.optString("sample_rate").toIntOrNull()
                    ?: f.optString("samplerate").toIntOrNull() ?: 0,
                bitDepth = f.optString("bit_depth").toIntOrNull()
                    ?: f.optString("bitdepth").toIntOrNull() ?: 0,
            )
        }
        return files
    }

    /** Unique-song count of an Archive item (derivatives collapsed). */
    fun archiveSongCount(root: JSONObject): Int =
        SonoraLogic.uniqueArchiveSongs(archiveFiles(root)).size

    /** Why archiveTrack() would return null for this document, or null if it succeeds. */
    fun archiveDropReason(root: JSONObject): String? {
        val filesJson = root.optJSONArray("files") ?: return "metadata has no files array"
        if (filesJson.length() == 0) return "metadata files array is empty"
        val songs = SonoraLogic.uniqueArchiveSongs(archiveFiles(root))
        if (songs.isEmpty()) return "no playable audio file in metadata"
        return null
    }

    /**
     * v1.1.1: an Archive item as an ALBUM — one track per unique song
     * (best format per song), each with its own stream URL, album set to
     * the item title so detail screens group naturally.
     */
    fun archiveAlbumTracks(
        root: JSONObject,
        identifier: String,
        fallbackTitle: String,
        fallbackCreator: String,
    ): List<AudioTrack> {
        val songs = SonoraLogic.uniqueArchiveSongs(archiveFiles(root))
        val meta = root.optJSONObject("metadata")
        val albumTitle = meta?.optString("title")?.ifBlank { null } ?: fallbackTitle
        val creator = meta?.optString("creator")?.ifBlank { null } ?: fallbackCreator
        return songs.mapIndexed { index, file ->
            val songTitle = file.fileTitle.ifBlank {
                file.name.substringBeforeLast('.').replace('_', ' ').trim()
            }
            AudioTrack(
                id = "archive_${identifier}_$index",
                sourceType = SourceTypes.ARCHIVE,
                title = songTitle.ifBlank { albumTitle },
                artist = creator,
                album = albumTitle,
                durationMs = (file.lengthSec * 1000).toLong(),
                mediaUri = SonoraLogic.archiveStreamUrl(identifier, file.name),
                artworkUri = "https://archive.org/services/img/$identifier",
                mimeType = when (SonoraLogic.archiveFormatRank(file.format)) {
                    0 -> "audio/flac"; 1 -> "audio/mpeg"; 2 -> "audio/ogg"; else -> null
                },
                sampleRateHz = file.sampleRateHz,
                bitDepth = file.bitDepth,
                attribution = "Internet Archive — $identifier",
                isCacheable = true,
                albumKey = "archive_album_archive_$identifier",
                folderPath = "archive.org/$identifier",
            )
        }
    }

    // ---------- v1.1.2: JioSaavn (unofficial public API mirrors) ----------
    // Live-verified shapes (23 Nov 2026, saavn.sumit.co): song objects
    // carry downloadUrl[] (12..320kbps) and image[] (50/150/500px)
    // directly in search results; names arrive HTML-entity-encoded
    // (&quot; etc.) and need decoding; language is a plain string.

    /** Decodes the handful of HTML entities the Saavn API emits in names. */
    fun decodeHtml(s: String): String = s
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

    /** Best image URL from a Saavn image array: 500x500 preferred, else the largest offered. */
    fun saavnImage(j: JSONObject): String? {
        val arr = j.optJSONArray("image") ?: return null
        var best: String? = null
        var bestRank = -1
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            val rank = when (o.optString("quality")) {
                "500x500" -> 3
                "150x150" -> 2
                "50x50" -> 1
                else -> 0
            }
            if (rank > bestRank) { bestRank = rank; best = url }
        }
        return best
    }

    /** Highest-quality stream URL from a downloadUrl array (320kbps first, then down). */
    fun saavnStreamUrl(j: JSONObject): String? {
        val arr = j.optJSONArray("downloadUrl") ?: return null
        var best: String? = null
        var bestKbps = -1
        var saverBest: String? = null
        var saverBestKbps = -1
        var lowest: String? = null
        var lowestKbps = Int.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            val kbps = o.optString("quality").filter { it.isDigit() }.toIntOrNull() ?: 0
            if (kbps > bestKbps) { bestKbps = kbps; best = url }
            if (kbps in 1..96 && kbps > saverBestKbps) { saverBestKbps = kbps; saverBest = url }
            if (kbps in 1 until lowestKbps) { lowestKbps = kbps; lowest = url }
        }
        // v1.1.31: data saver prefers the best stream at or
        // under 96 kbps, falling back to the lowest available.
        return if (dataSaver) saverBest ?: lowest ?: best else best
    }

    /** Chosen stream bitrate (kbps) for a song object, 0 when no downloadUrl. */
    fun saavnBitrateKbps(j: JSONObject): Int {
        val arr = j.optJSONArray("downloadUrl") ?: return 0
        var best = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("url").isBlank()) continue
            val kbps = o.optString("quality").filter { it.isDigit() }.toIntOrNull() ?: 0
            if (kbps > best) best = kbps
        }
        return best
    }

    /** Primary artist names of a Saavn song/album object, joined for display. */
    fun saavnArtists(j: JSONObject): String {
        val artists = j.optJSONObject("artists") ?: return ""
        val primary = artists.optJSONArray("primary")
        val names = ArrayList<String>()
        if (primary != null) {
            for (i in 0 until primary.length()) {
                val n = primary.optJSONObject(i)?.optString("name")?.let { decodeHtml(it) }
                if (!n.isNullOrBlank() && n !in names) names += n
            }
        }
        if (names.isEmpty()) {
            val all = artists.optJSONArray("all")
            if (all != null) {
                for (i in 0 until all.length()) {
                    val o = all.optJSONObject(i) ?: continue
                    if (o.optString("role") != "singer") continue
                    val n = decodeHtml(o.optString("name"))
                    if (n.isNotBlank() && n !in names) names += n
                }
            }
        }
        return names.joinToString(", ")
    }

    /** Saavn song object -> unified Track. Stream URL comes from the payload's downloadUrl. */
    fun saavnTrack(j: JSONObject): AudioTrack? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        val stream = saavnStreamUrl(j) ?: return null
        val albumObj = j.optJSONObject("album")
        // v1.1.9 (brand sweep): no JioSaavn branding in ANY mapped
        // field — these strings render across the whole UI. The
        // attribution is the artist alone (older persisted payloads
        // with the brand prefix are stripped at display time by
        // SonoraLogic.displayAttribution).
        val artist = saavnArtists(j).ifBlank { "Unknown Artist" }
        return AudioTrack(
            id = "saavn_$id",
            sourceType = SourceTypes.SAAVN,
            title = decodeHtml(j.optString("name")).ifBlank { "Untitled" },
            artist = artist,
            album = albumObj?.optString("name")?.let { decodeHtml(it) }
                ?.ifBlank { "Unknown Album" } ?: "Unknown Album",
            durationMs = j.optLong("duration") * 1000L,
            mediaUri = stream,
            artworkUri = saavnImage(j),
            mimeType = "audio/mp4",
            bitrateKbps = saavnBitrateKbps(j),
            attribution = artist,
            // Unofficial API: no download-permission signal; streaming only.
            isCacheable = false,
            // v1.1.3 (item 18): the song's own album id from the API,
            // as the AlbumInfo key the detail path expects.
            albumKey = albumObj?.optString("id")?.takeIf { it.isNotBlank() }
                ?.let { "saavn_album_$it" } ?: "",
            folderPath = "jiosaavn.com",
            // v1.1.33: release year for trending new-song bias.
            releaseYear = j.optString("year").toIntOrNull() ?: j.optInt("year"),
        )
    }

    /**
     * Maps a Saavn songs array. When [preferTelugu] is set, tracks whose
     * language is "telugu" come first (stable partition — nothing is
     * dropped, order inside each group is the API's own ranking).
     */
    fun saavnTracks(
        items: List<JSONObject>,
        preferTelugu: Boolean,
        // v1.1.18 (Workstream D): the language whose tracks pin
        // first when [preferTelugu] is set — the flag's name is
        // historical (Telugu was the only suggestion language
        // before v1.1.18); the pinned language now follows the
        // query's language.
        preferLanguage: String = "telugu",
    ): List<AudioTrack> {
        val mapped = items.mapNotNull { j ->
            val t = saavnTrack(j) ?: return@mapNotNull null
            (j.optString("language").equals(preferLanguage, ignoreCase = true)) to t
        }
        if (!preferTelugu) return mapped.map { it.second }
        val (preferred, rest) = mapped.partition { it.first }
        return (preferred + rest).map { it.second }
    }

    /** Saavn album search/detail object -> AlbumInfo card (key saavn_album_{id}). */
    fun saavnAlbum(j: JSONObject): AlbumInfo? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        return AlbumInfo(
            key = "saavn_album_$id",
            name = decodeHtml(j.optString("name")).ifBlank { "Album" },
            artist = saavnArtists(j).ifBlank { "Unknown Artist" },
            artworkUri = saavnImage(j),
            trackCount = saavnSongCount(j),
            sourceType = SourceTypes.SAAVN,
            // v1.1.34: Movies timeline fields (year may be string or int).
            year = j.optString("year").toIntOrNull() ?: j.optInt("year"),
            language = j.optString("language").trim()
                .replaceFirstChar { it.uppercase() },
        )
    }

    /** Saavn playlist object -> AlbumInfo card (key saavn_playlist_{id}). */
    fun saavnPlaylist(j: JSONObject): AlbumInfo? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        return AlbumInfo(
            key = "saavn_playlist_$id",
            name = decodeHtml(j.optString("name")).ifBlank { "Playlist" },
            artist = "Online playlist",
            artworkUri = saavnImage(j),
            trackCount = saavnSongCount(j),
            sourceType = SourceTypes.SAAVN,
        )
    }

    /**
     * v1.1.35: real song count from any field the mirrors use.
     * Live-verified 24 Dec 2026: album SEARCH objects carry NO
     * count field at all (keys: artists/description/explicitContent/
     * id/image/language/name/playCount/type/url/year) — that is why
     * every Movies card showed "0 songs". Detail objects carry a
     * songs array. 0 = unknown, never displayed for Movies.
     */
    fun saavnSongCount(j: JSONObject): Int {
        j.optJSONArray("songs")?.let { if (it.length() > 0) return it.length() }
        j.optJSONArray("list")?.let { if (it.length() > 0) return it.length() }
        for (key in listOf("songCount", "song_count", "totalSongs", "total_songs", "count")) {
            val v = j.optInt(key, 0)
            if (v > 0) return v
            val s = j.optString(key).toIntOrNull() ?: 0
            if (s > 0) return s
        }
        return 0
    }

    /**
     * v1.1.3 (item 9): song objects inside a Saavn album/playlist
     * DETAIL response, tolerant of every shape the mirrors actually
     * return: data.songs (sumit/vercel, live-verified 23 Nov 2026 on
     * playlist 1170578801 "Telugu 1990s"), data.list (the original
     * JioSaavn API names the playlist song array "list"; some mirror
     * builds pass it through), data as a bare array (songs-endpoint
     * style), or a top-level songs array. First non-empty wins.
     */
    fun saavnDetailSongs(root: JSONObject?): List<JSONObject> {
        if (root == null) return emptyList()
        val dataObj = root.optJSONObject("data")
        val candidates = listOfNotNull(
            dataObj?.optJSONArray("songs"),
            dataObj?.optJSONArray("list"),
            root.optJSONArray("data"),
            root.optJSONArray("songs"),
        )
        for (arr in candidates) {
            if (arr.length() == 0) continue
            val out = ArrayList<JSONObject>()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out += it }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    /** Saavn artist search object -> ArtistInfo (key saavn_artist_{id}). */
    fun saavnArtist(j: JSONObject): ArtistInfo? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        return ArtistInfo(
            key = "saavn_artist_$id",
            name = decodeHtml(j.optString("name")).ifBlank { "Artist" },
            artworkUri = saavnImage(j),
            trackCount = 0,
            sourceType = SourceTypes.SAAVN,
        )
    }
}
