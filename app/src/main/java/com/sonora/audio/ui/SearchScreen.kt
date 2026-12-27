package com.sonora.audio.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.audio.data.AlbumInfo
import com.sonora.audio.data.ArtistInfo
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import com.sonora.audio.remote.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Unified search (Phase 5): 400ms debounce, source chips
 * All / Saavn / Local / Archive / Audius / Jamendo.
 * The Jamendo chip is disabled with a note while no API key is
 * configured. Local results are instant; remote sources merge in
 * without blocking them.
 *
 * v1.1.3 — "Sticky Tabs" results layout (user-picked Variation 1):
 * below the source chips, a category tab row
 * (Songs / Albums / Artists / Playlists) stays pinned while the
 * results area below shows ONLY the selected category, full list.
 * Default category is Songs. Playlists are split out of the album
 * cards by key prefix (see [SonoraLogic.splitAlbumsPlaylists]).
 */
/**
 * v1.1.12 (BUG 2): Search's result DATA, owned by MainActivity —
 * same retention discipline as Home's feeds. The debounced effect
 * records the "<query>|<chip>" stamp it last served; a tab return
 * with the same query/chip finds the results here and refetches
 * nothing.
 */
class SearchFeedState {
    val remoteResults = mutableStateOf<MusicRepository.UnifiedResults?>(null)
    var servedStamp: String? = null
}

@Composable
fun SearchScreen(ui: SonoraUi, feeds: SearchFeedState, resetToken: Int = 0) {
    // Search holds NO overlay state of its own — every detail it
    // opens (album / artist / playlist) pushes onto MainActivity's
    // per-tab detail stack (v1.1.12, BUG 3). Its
    // query/chip/category below are the tab's ROOT controls, not
    // overlays, and are deliberately preserved across nav taps
    // (wiping a half-typed query on a tab re-tap would lose user
    // input, and there is no deeper Search page to back out of).
    // [resetToken] is accepted for symmetry with the other tabs
    // and intentionally not consumed.
    @Suppress("UNUSED_VARIABLE") val navResetToken = resetToken
    // v1.1.9 (AUDIT P2-3): query/chip/category survive process death.
    var query by rememberSaveable { mutableStateOf("") }
    var chip by rememberSaveable { mutableStateOf("ALL") }
    var category by rememberSaveable { mutableStateOf("Songs") }
    // v1.1.12 (BUG 2): retained in the activity-scoped holder.
    var remoteResults by feeds.remoteResults
    var searching by remember { mutableStateOf(false) }
    var recentSearches by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchesVersion by remember { mutableIntStateOf(0) }
    // v1.1.9 (AUDIT P1-8): recent-search reads run on IO.
    LaunchedEffect(ui.version, searchesVersion) {
        recentSearches = withContext(Dispatchers.IO) { ui.store.recentSearches() }
    }

    val jamendoReady = ui.repository.jamendo.isConfigured()

    // Debounced unified search.
    // v1.1.9 (AUDIT P1-4): the previous query's results are cleared
    // the moment the query/chip changes — stale rows are never left
    // tappable under a new query — and a generation counter guards
    // the assignment, so a slow earlier search can never overwrite
    // a newer one. (The HTTP calls themselves are cancellable now,
    // so the effect's cancellation actually stops the network work.)
    var searchGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, chip) {
        // v1.1.12 (BUG 2): retained results for THIS query/chip —
        // a plain tab return skips the clear + refetch entirely
        // and the lists below render the holder's data at once.
        // A changed query/chip falls through to the v1.1.9 hygiene
        // path (clear first, generation-guarded assignment).
        val stamp = "$query|$chip"
        if (feeds.servedStamp == stamp && feeds.remoteResults.value != null) {
            searching = false
            return@LaunchedEffect
        }
        val generation = ++searchGeneration
        remoteResults = null
        if (query.isBlank()) {
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(400)
        val results = when {
            chip == "ALL" -> ui.repository.searchAll(query)
            chip == SourceTypes.LOCAL -> null // local groups are computed synchronously below
            // Full per-source results so the category tabs have real
            // albums / playlists / artists under every source chip.
            else -> ui.repository.searchSourceFull(chip, query)
        }
        if (generation != searchGeneration) return@LaunchedEffect // superseded
        remoteResults = results
        feeds.servedStamp = stamp
        searching = false
        withContext(Dispatchers.IO) { ui.store.recordSearch(query) }
        searchesVersion++
    }

    val localGroups = remember(query, ui.localTracks) {
        if (query.isBlank()) null else SonoraLogic.searchLocal(query, ui.localTracks)
    }

    val tracks: List<AudioTrack> = when {
        query.isBlank() -> emptyList()
        chip == "ALL" -> remoteResults?.tracks ?: (localGroups?.tracks ?: emptyList())
        chip == SourceTypes.LOCAL -> localGroups?.tracks ?: emptyList()
        else -> remoteResults?.tracks ?: emptyList()
    }
    val albumCards: List<AlbumInfo> = when {
        query.isBlank() -> emptyList()
        chip == "ALL" -> remoteResults?.albums ?: (localGroups?.albums ?: emptyList())
        chip == SourceTypes.LOCAL -> localGroups?.albums ?: emptyList()
        else -> remoteResults?.albums ?: emptyList()
    }
    val artists: List<ArtistInfo> = when {
        query.isBlank() -> emptyList()
        chip == "ALL" -> remoteResults?.artists ?: (localGroups?.artists ?: emptyList())
        chip == SourceTypes.LOCAL -> localGroups?.artists ?: emptyList()
        else -> remoteResults?.artists ?: emptyList()
    }
    val (albums, playlists) = remember(albumCards) { SonoraLogic.splitAlbumsPlaylists(albumCards) }
    val (currentId, playingNow) = ui.playingState()
    val pendingId = ui.pendingState()

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            // v1.1.9: placeholder can never wrap (input sweep).
            placeholder = {
                Text(
                    "Search songs, albums, artists", maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val chips = listOf(
                // v1.1.9 (brand sweep): the SAAVN chip reads "Online".
                "ALL" to "All", SourceTypes.SAAVN to "Online", SourceTypes.LOCAL to "Local",
                SourceTypes.ARCHIVE to "Archive",
                SourceTypes.AUDIUS to "Audius", SourceTypes.JAMENDO to "Jamendo",
            )
            items(chips, key = { it.first }) { (value, label) ->
                val enabled = value != SourceTypes.JAMENDO || jamendoReady
                FilterChip(
                    selected = chip == value,
                    enabled = enabled,
                    onClick = { chip = value },
                    label = { Text(if (value == SourceTypes.JAMENDO && !jamendoReady) "Jamendo (no key)" else label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = So.Accent,
                        selectedLabelColor = So.OnAccent,
                    ),
                )
            }
        }

        // v1.1.1: per-source status line — which source answered, which failed.
        val statusText = remoteResults?.sourceStatus?.values
            ?.filter { it.isNotBlank() }?.joinToString("  •  ")
        if (!statusText.isNullOrBlank() && query.isNotBlank()) {
            Text(
                statusText,
                color = So.Muted,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (query.isBlank()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (So.showRecentSearches && recentSearches.isNotEmpty()) {
                    item { SectionHeader("Recent searches") }
                    items(recentSearches, key = { it }) { recent ->
                        Row(
                            Modifier.fillMaxWidth().clickable { query = recent }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(recent, color = So.Text, modifier = Modifier.weight(1f))
                        }
                    }
                    item {
                        Text(
                            "Clear recent searches",
                            color = So.Accent,
                            modifier = Modifier.clickable {
                                ui.store.clearSearchHistory()
                                recentSearches = emptyList()
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                item { SectionHeader("Browse genres") }
                val genres = listOf("Classical", "Jazz", "Rock", "Piano", "Electronic", "Folk", "Blues", "Ambient")
                items(genres.chunked(2), key = { it.joinToString("|") }) { pair ->
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { genre ->
                            Card(
                                modifier = Modifier.weight(1f).height(56.dp).clickable { query = genre },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = So.Elevated),
                            ) {
                                Text(
                                    genre, color = So.Text,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            return@Column
        }

        // v1.1.3: sticky category tabs — pinned in the fixed header
        // area; the results area below shows only this category.
        val categories = listOf(
            "Songs" to tracks.size,
            "Albums" to albums.size,
            "Artists" to artists.size,
            "Playlists" to playlists.size,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(categories, key = { it.first }) { (name, count) ->
                FilterChip(
                    selected = category == name,
                    onClick = { category = name },
                    label = { Text(if (count > 0) "$name ($count)" else name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = So.Accent,
                        selectedLabelColor = So.OnAccent,
                    ),
                )
            }
        }

        val categoryEmpty = when (category) {
            "Albums" -> albums.isEmpty()
            "Artists" -> artists.isEmpty()
            "Playlists" -> playlists.isEmpty()
            else -> tracks.isEmpty()
        }
        if (searching && categoryEmpty) {
            ShimmerList(4)
            return@Column
        }
        if (categoryEmpty) {
            EmptyErrorState(
                title = "No ${category.lowercase()} found",
                message = when (category) {
                    "Songs" -> "Nothing matched \"$query\" in the enabled sources. " +
                        (statusText?.let { "Sources: $it." } ?: "Try a different search.")
                    "Playlists" -> "No playlists matched \"$query\". Playlists come from Online, Audius and the Internet Archive."
                    else -> "No ${category.lowercase()} matched \"$query\" in the enabled sources."
                },
            )
            return@Column
        }

        // v1.1.4: category switches fade through instead of cutting.
        androidx.compose.animation.AnimatedContent(
            targetState = category,
            transitionSpec = {
                androidx.compose.animation.fadeIn(
                    androidx.compose.animation.core.tween(180),
                ) togetherWith androidx.compose.animation.fadeOut(
                    androidx.compose.animation.core.tween(120),
                )
            },
            label = "searchCategory",
        ) { shownCategory ->
        when (shownCategory) {
            "Albums", "Playlists" -> {
                val cards = if (shownCategory == "Albums") albums else playlists
                LazyColumn(Modifier.fillMaxSize()) {
                    items(cards, key = { it.key }) { album ->
                        Row(
                            Modifier.fillMaxWidth().clickable { ui.onAlbum(album) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .animateItem(),
                        ) {
                            ArtworkImage(album.artworkUri, 48.dp)
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(album.name, color = So.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    album.artist + " • " + SonoraLogic.sourceDisplayName(album.sourceType),
                                    color = So.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
            "Artists" -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(artists, key = { it.key }) { artist ->
                        Row(
                            Modifier.fillMaxWidth().clickable { ui.onArtist(artist) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .animateItem(),
                        ) {
                            ArtworkImage(artist.artworkUri, 48.dp, 24.dp)
                            Spacer(Modifier.padding(horizontal = 6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(artist.name, color = So.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${artist.trackCount} track(s) • " + SonoraLogic.sourceDisplayName(artist.sourceType),
                                    color = So.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentId,
                            isPlaying = playingNow && track.id == currentId,
                            isPending = track.id == pendingId,
                            isFavorite = track.id in ui.favorites,
                            // v1.1.34: tapped song, then Trending
                            // loop — never search order.
                            onClick = { ui.onSearchPlay(track, query) },
                            onOptions = { ui.onOptions(track) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
        }
    }
}
