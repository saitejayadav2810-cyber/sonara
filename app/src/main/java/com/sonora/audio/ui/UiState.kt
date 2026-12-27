package com.sonora.audio.ui

import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.CacheManager
import com.sonora.audio.data.LocalStore
import com.sonora.audio.data.SettingsStore
import com.sonora.audio.player.PlayerController
import com.sonora.audio.remote.MusicRepository

/** Everything a screen needs, passed down from MainActivity. */
class SonoraUi(
    val store: LocalStore,
    val settings: SettingsStore,
    val repository: MusicRepository,
    val controller: PlayerController,
    val cache: CacheManager,
    val localTracks: List<AudioTrack>,
    val favorites: Set<String>,
    val version: Int,
    val scanning: Boolean,
    val onPlay: (List<AudioTrack>, Int) -> Unit,
    /**
     * v1.1.34: list play with a context label (Trending, movie,
     * playlist...). Same loop queue as [onPlay]; the label shows
     * in the queue sheet ("Playing from ...").
     */
    val onPlayContext: (List<AudioTrack>, Int, String) -> Unit =
        { tracks, index, _ -> onPlay(tracks, index) },
    /**
     * v1.1.34 (user order 24 Dec 2026): Search-only play entry —
     * tapped song first, then NEXT jumps to the Trending list and
     * loops through it. Never the search results in order.
     * Wired in MainActivity.
     */
    val onSearchPlay: (AudioTrack, String) -> Unit = { _, _ -> },
    val onOptions: (AudioTrack) -> Unit,
    val onAlbum: (AlbumInfo) -> Unit,
    val onArtist: (ArtistInfo) -> Unit,
    val onPlaylist: (Long) -> Unit,
    val onChanged: () -> Unit,
    val onScan: () -> Unit,
) {
    /** Resolves stored track ids to tracks: local scan first, then saved remote payloads. */
    fun resolve(ids: List<String>): List<AudioTrack> {
        val byId = localTracks.associateBy { it.id }
        return ids.mapNotNull { id -> byId[id] ?: store.trackPayload(id) }
    }

    fun albumTracks(album: AlbumInfo): List<AudioTrack> =
        localTracks.filter {
            it.album.equals(album.name, ignoreCase = true) &&
                it.artist.equals(album.artist, ignoreCase = true) ||
                (it.album.equals(album.name, ignoreCase = true) && album.sourceType != com.sonora.audio.data.SourceTypes.LOCAL)
        }.ifEmpty { localTracks.filter { it.album.equals(album.name, ignoreCase = true) } }

    fun artistTracks(artist: ArtistInfo): List<AudioTrack> =
        localTracks.filter { it.artist.equals(artist.name, ignoreCase = true) }
}
