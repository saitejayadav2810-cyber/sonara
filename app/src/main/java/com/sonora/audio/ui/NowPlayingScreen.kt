package com.sonora.audio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.DspLogic
import com.sonora.audio.data.SonoraLogic
import com.sonora.audio.data.SourceTypes
import com.sonora.audio.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/**
 * Now Playing — v1.1.8 rebuild to the user-locked "C3c" design
 * (mock: sonora-player-clean-mock/c3c-player.png): edge-bleed
 * artwork over the top ~49% of the screen with the NOW PLAYING
 * header overlaid and a soft fade at its bottom edge; BELOW it,
 * everything centred and quiet — title / artist / album, a single
 * pill quality chip, a thin seek line with the times under its
 * ends, the transport row with a SMALL frosted-glass play/pause
 * button (62 dp, translucent, thin light border) carrying a soft
 * breathing pulse while playing, a quiet action row — Like / EQ /
 * Queue / Info ONLY — and an outlined full-width
 * "＋ Add to Playlist" button under it.
 *
 * Standing user orders baked in: NO Speed, NO Timer and NO pro
 * features (spectrum / meters / A-B / pitch / mono / route / RG)
 * on this screen — their engine code stays dormant elsewhere;
 * NO standalone Lyrics button and no lyrics surface in the
 * player at all. v1.1.14 added the shuffle-twist / repeat-spin
 * tap animations (kept). v1.1.15 gave the title a plain
 * end-ellipsis instead of the marquee. v1.1.17 REMOVES the
 * karaoke mic button and the karaoke lyrics band entirely —
 * the feature is deleted end-to-end (benchmark verdict:
 * 30-second separation is impossible on this hardware class;
 * the user's standing rule ordered removal). v1.1.22 puts the
 * Download icon at that same right-end spot: the quality chip
 * stays centred, the icon stays quiet, and its thin progress
 * line speaks the seek line's language.
 * Behaviours are the
 * v1.1.4 ones, unchanged: artwork swipe from ABSOLUTE pointer
 * positions (left = next, right = previous item, no restart
 * detour), direction-aware artwork slide, scrub-on-release seek,
 * like state, queue / EQ / info navigation, status-bar insets,
 * both themes. Spec bug rule 1: the 250 ms progress flow is
 * collected ONLY inside [SeekBarSection].
 */
@Composable
fun NowPlayingScreen(
    ui: SonoraUi,
    controller: PlayerController,
    onCollapse: () -> Unit,
    onShowQueue: () -> Unit,
    onShowAudioInfo: (AudioTrack) -> Unit,
    onOptions: (AudioTrack) -> Unit,
    onShowEqualizer: () -> Unit = {},
) {
    val queue by controller.queue.collectAsState()
    val index by controller.currentIndex.collectAsState()
    val isPlaying by controller.isPlaying.collectAsState()
    val shuffle by controller.shuffle.collectAsState()
    val repeat by controller.repeatMode.collectAsState()
    val liveFormat by controller.liveFormat.collectAsState()
    val track = queue.getOrNull(index)

    if (track == null) {
        EmptyErrorState(
            title = "Nothing playing",
            message = "Pick a track from your library to start listening.",
            actionLabel = "Close",
            onAction = onCollapse,
        )
        return
    }

    val isFavorite = track.id in ui.favorites
    val bitPerfect by com.sonora.audio.player.DspRuntime.bitPerfectActive.collectAsState()

    // v1.1.14: shuffle twist / repeat spin, fired ONLY from the
    // transport tap handlers. System animator scale 0 = instant
    // (the values are simply never animated).
    val context = androidx.compose.ui.platform.LocalContext.current
    val animationsOn = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    val shuffleTwist = remember { Animatable(0f) }
    val repeatSpin = remember { Animatable(0f) }

    // v1.1.22: Download icon at the former karaoke mic spot (right
    // end of the quality-chip row). State comes from the real
    // download engine: cached checks run on IO, progress comes
    // from CacheManager's flow, and a Wi-Fi-blocked tap leaves a
    // visible waiting state instead of failing silently.
    val downloadMotionMs = SonoraLogic.motionDurations(So.motionMode, animationsOn).enterMs
    val downloadProgress by ui.cache.progress.collectAsState()
    var waitingForWifiTrackId by remember { mutableStateOf<String?>(null) }
    val downloadCached by produceState(false, track.id, ui.version, downloadProgress) {
        value = withContext(Dispatchers.IO) { ui.cache.isCached(track.id) }
    }
    val downloadActive = ui.cache.isDownloading(track.id) || downloadProgress.containsKey(track.id)
    val downloadState = SonoraLogic.downloadIconState(
        cacheAllowed = DspLogic.cacheAllowed(track),
        isRemote = track.sourceType != SourceTypes.LOCAL,
        isCached = downloadCached,
        isDownloading = downloadActive,
        waitingForWifi = waitingForWifiTrackId == track.id,
    )
    val downloadDrop = remember { Animatable(0f) }
    val downloadDoneScale = remember { Animatable(1f) }
    var previousDownloadState by remember(track.id) { mutableStateOf(downloadState) }
    LaunchedEffect(track.id, downloadState) {
        if (previousDownloadState == SonoraLogic.DownloadIconState.DOWNLOADING &&
            downloadState == SonoraLogic.DownloadIconState.DONE &&
            downloadMotionMs > 0
        ) {
            downloadDoneScale.snapTo(0.75f)
            downloadDoneScale.animateTo(1.12f, tween(downloadMotionMs))
            downloadDoneScale.animateTo(1f, tween(downloadMotionMs))
        }
        previousDownloadState = downloadState
        if (downloadState == SonoraLogic.DownloadIconState.DONE ||
            downloadState == SonoraLogic.DownloadIconState.DOWNLOADING
        ) {
            waitingForWifiTrackId = null
        }
    }

    // Artwork slide direction: +1 = forward (next), -1 = back (previous).
    var artDir by remember { mutableIntStateOf(1) }
    fun goNext() { artDir = 1; controller.next() }
    // Transport BUTTON: standard behaviour (restart-first rule).
    fun goPrevious() { artDir = -1; controller.previous() }
    // Artwork SWIPE (E): straight to the previous item, never a
    // restart-only detour.
    fun goPreviousSwipe() { artDir = -1; controller.forcePreviousItem() }

    val animScope = rememberCoroutineScope()

    // Item 9: Like pop + burst. likeAnim runs 0→1 over ~450 ms and
    // is fired ONLY from the Like tap handler (never from
    // recomposition); likeBurst selects the pop+burst mapping
    // (liking) over the subtle shrink mapping (unliking).
    val likeAnim = remember { Animatable(0f) }
    var likeBurst by remember { mutableStateOf(false) }

    // Item 2/4: the big Add to Playlist button opens the redesigned
    // popup (item 3) for the CURRENT track.
    var showAddToPlaylist by rememberSaveable { mutableStateOf(false) }
    if (showAddToPlaylist) {
        AddToPlaylistDialog(
            ui = ui,
            track = track,
            onDone = { showAddToPlaylist = false },
            onBack = { showAddToPlaylist = false },
        )
    }

    // Quality chip data: track fields first, live player Format fills
    // the gaps for streams (real values only — never invented).
    val chipTrack = remember(track, liveFormat) {
        if (track.sampleRateHz > 0) track
        else track.copy(sampleRateHz = liveFormat.sampleRateHz)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(So.Background),
    ) {
        // C3c proportion: the artwork zone takes ~49% of the height.
        val artHeight = maxHeight * 0.49f
        // Insets: no hand-added bar padding here — since v1.1.10
        // this screen renders INSIDE the MainActivity Scaffold and
        // its padding insets the whole screen, so the edge-bleed
        // artwork starts BELOW the status bar and the transport
        // ends above the nav bar.
        Column(Modifier.fillMaxSize()) {
            // ---------- artwork zone (edge-bleed) ----------
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(artHeight)
                    .pointerInput(track.id, So.artworkSwipeEnabled) {
                        if (!So.artworkSwipeEnabled) return@pointerInput
                        // (E) Displacement from ABSOLUTE pointer
                        // positions — immune to the framework drag
                        // delta sign that inverted v1.1.3's swipes.
                        var startX = 0f
                        var lastX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                lastX = offset.x
                            },
                            onDragEnd = {
                                when (SonoraLogic.swipeAction(lastX - startX)) {
                                    SonoraLogic.SwipeAction.NEXT -> goNext()
                                    SonoraLogic.SwipeAction.PREVIOUS -> goPreviousSwipe()
                                    SonoraLogic.SwipeAction.NONE -> Unit
                                }
                            },
                        ) { change, _ -> lastX = change.position.x }
                    },
            ) {
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (slideInHorizontally(tween(250)) { w -> artDir * w } + fadeIn(tween(250))) togetherWith
                            (slideOutHorizontally(tween(250)) { w -> -artDir * w } + fadeOut(tween(200)))
                    },
                    label = "artworkSlide",
                    modifier = Modifier.fillMaxSize(),
                ) { shownTrack ->
                    ArtworkFill(shownTrack.artworkUri, shownTrack.album)
                }
                // Soft fade: artwork melts into the themed background.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, So.Background),
                            ),
                        ),
                )
                // Top scrim so the overlaid header stays readable
                // over any artwork, in Dark and Light alike.
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                            ),
                        ),
                )
                // Header overlaid on the artwork (mock C3c).
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onCollapse, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Collapse now playing",
                            tint = Color.White,
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "NOW PLAYING",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 2.sp,
                        )
                        Text(
                            // v1.1.9 (brand sweep): neutral source
                            // name — "Online • <album>", never the
                            // catalog's brand.
                            SonoraLogic.sourceDisplayName(track.sourceType) +
                                " • " + track.album,
                            color = Color.White, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = { onOptions(track) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Track options", tint = Color.White,
                        )
                    }
                }
            }

            // ---------- body: centred and quiet (mock C3c) ----------
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(4.dp))
                // v1.1.15 (Workstream A): the title block is TEXT
                // ONLY — no control overlays it anymore. Title,
                // artist and album each take the full row width
                // with a clean end-ellipsis (the v1.1.14 marquee
                // title and the mic at the block's right edge are
                // gone: long artists ran under the mic and clipped).
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        track.title,
                        color = So.Text,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        track.artist,
                        color = So.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    if (track.album.isNotBlank()) {
                        Text(
                            track.album,
                            color = So.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Single pill quality chip (tap = Audio Info, as before).
                // v1.1.9: this chip is now the ONLY format badge in
                // the app, and the Settings toggle (retargeted to
                // "Quality chip in player", default ON) controls it.
                // v1.1.22: the Download icon sits at the former
                // karaoke mic spot — the row's right end — while the
                // chip itself stays centred.
                Box(Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        if (So.showFormatBadges) {
                            Text(
                                SonoraLogic.formatBadge(chipTrack),
                                color = So.Accent.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .border(
                                        1.dp, So.Accent.copy(alpha = 0.45f),
                                        RoundedCornerShape(50),
                                    )
                                    .clickable { onShowAudioInfo(track) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        if (bitPerfect) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "BIT-PERFECT", color = So.OnAccent,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(So.Accent)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (downloadState != SonoraLogic.DownloadIconState.HIDDEN) {
                        val downloadDescription = when (downloadState) {
                            SonoraLogic.DownloadIconState.DONE -> "Downloaded"
                            SonoraLogic.DownloadIconState.DOWNLOADING ->
                                "Downloading ${downloadProgress[track.id] ?: 0} percent, tap to cancel"
                            SonoraLogic.DownloadIconState.WAITING_WIFI -> "Waiting for Wi-Fi"
                            SonoraLogic.DownloadIconState.NOT_ALLOWED -> "Download not allowed for this source"
                            else -> "Download"
                        }
                        IconButton(
                            onClick = {
                                when (downloadState) {
                                    SonoraLogic.DownloadIconState.READY,
                                    SonoraLogic.DownloadIconState.WAITING_WIFI -> {
                                        if (downloadMotionMs > 0) {
                                            animScope.launch {
                                                downloadDrop.snapTo(0f)
                                                downloadDrop.animateTo(1f, tween(downloadMotionMs))
                                                downloadDrop.snapTo(0f)
                                            }
                                        }
                                        val result = ui.cache.enqueue(track)
                                        waitingForWifiTrackId =
                                            if (result == com.sonora.audio.data.CacheManager.EnqueueResult.WIFI_BLOCKED) {
                                                track.id
                                            } else {
                                                null
                                            }
                                        ui.onChanged()
                                    }
                                    SonoraLogic.DownloadIconState.DOWNLOADING -> {
                                        ui.cache.cancel(track.id)
                                        ui.onChanged()
                                    }
                                    SonoraLogic.DownloadIconState.NOT_ALLOWED -> {
                                        android.widget.Toast.makeText(
                                            context,
                                            "Online songs are streaming-only",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    else -> Unit
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .semantics { contentDescription = downloadDescription },
                        ) {
                            DownloadStateIcon(
                                state = downloadState,
                                progress = downloadProgress[track.id],
                                drop = downloadDrop.value,
                                doneScale = downloadDoneScale.value,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                SeekBarSection(controller)

                Spacer(Modifier.height(18.dp))
                // Transport — quiet shuffle/repeat at the ends, the
                // frosted-glass play/pause at the centre.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            controller.setShuffle(!shuffle)
                            if (animationsOn) {
                                animScope.launch {
                                    shuffleTwist.snapTo(0f)
                                    shuffleTwist.animateTo(1f, tween(300))
                                }
                            }
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        val twist = shuffleTwist.value
                        Icon(
                            ShuffleIcon, contentDescription = "Shuffle",
                            tint = if (shuffle) So.Accent else So.Muted,
                            modifier = Modifier.size(20.dp).graphicsLayer {
                                rotationY = 360f * twist
                                val pulse = 1f + 0.18f * sin(Math.PI * twist.toDouble()).toFloat()
                                scaleX = pulse
                                scaleY = pulse
                                cameraDistance = 24f
                            },
                        )
                    }
                    IconButton(onClick = { goPrevious() }, modifier = Modifier.size(56.dp)) {
                        Icon(
                            SkipPreviousIcon, contentDescription = "Previous track",
                            tint = So.Text, modifier = Modifier.size(34.dp),
                        )
                    }
                    PlayPauseGlassButton(
                        isPlaying = isPlaying,
                        animationsOn = animationsOn,
                        onClick = { controller.togglePlayPause() },
                    )
                    IconButton(onClick = { goNext() }, modifier = Modifier.size(56.dp)) {
                        Icon(
                            SkipNextIcon, contentDescription = "Next track",
                            tint = So.Text, modifier = Modifier.size(34.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            controller.cycleRepeat()
                            if (animationsOn) {
                                animScope.launch {
                                    repeatSpin.snapTo(0f)
                                    repeatSpin.animateTo(1f, tween(300))
                                }
                            }
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                RepeatIcon, contentDescription = "Repeat mode",
                                tint = if (repeat != Player.REPEAT_MODE_OFF) So.Accent else So.Muted,
                                modifier = Modifier.size(20.dp).graphicsLayer {
                                    rotationZ = 360f * repeatSpin.value
                                },
                            )
                            if (repeat == Player.REPEAT_MODE_ONE) {
                                Text("1", color = So.Accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Leftover height collects here, so the action row
                // and the playlist button sit at the bottom.
                Spacer(Modifier.weight(1f))

                // ---------- quiet action row: Like / EQ / Queue / Info ----------
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerAction(
                        label = "Like",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val nowFavorite = !isFavorite
                            ui.store.setFavorite(track, nowFavorite)
                            ui.onChanged()
                            animScope.launch {
                                likeBurst = nowFavorite
                                likeAnim.snapTo(0f)
                                likeAnim.animateTo(1f, tween(450))
                            }
                        },
                    ) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            // Item 9 burst layer: an expanding ring +
                            // six sparks, geometry from SonoraLogic,
                            // drawn only while the tap animation runs.
                            val p = likeAnim.value
                            if (likeBurst && p > 0f && p < 1f) {
                                Canvas(Modifier.fillMaxSize()) {
                                    val particles = SonoraLogic.likeBurstParticles(p)
                                    val centre = Offset(size.width / 2f, size.height / 2f)
                                    val dist = particles.firstOrNull()?.distanceFraction ?: 0f
                                    drawCircle(
                                        color = So.Accent.copy(alpha = (1f - p) * 0.55f),
                                        radius = size.minDimension / 2f * (0.45f + 0.55f * dist),
                                        center = centre,
                                        style = Stroke(width = 1.5.dp.toPx()),
                                    )
                                    particles.forEach { particle ->
                                        val rad = Math.toRadians(particle.angleDeg.toDouble())
                                        val r = dist * size.minDimension * 0.46f
                                        drawCircle(
                                            color = So.Accent.copy(alpha = particle.alpha),
                                            radius = 2.6.dp.toPx() * particle.scale,
                                            center = Offset(
                                                centre.x + (cos(rad) * r).toFloat(),
                                                centre.y + (sin(rad) * r).toFloat(),
                                            ),
                                        )
                                    }
                                }
                            }
                            val heartScale = if (likeBurst) {
                                SonoraLogic.likePopScale(likeAnim.value)
                            } else {
                                1f - 0.18f * sin(Math.PI * likeAnim.value).toFloat()
                            }
                            Icon(
                                if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (isFavorite) So.Accent else So.Muted,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = heartScale
                                    scaleY = heartScale
                                },
                            )
                        }
                    }
                    PlayerAction(label = "EQ", modifier = Modifier.weight(1f), onClick = onShowEqualizer) {
                        Icon(EqIcon, contentDescription = "Equalizer", tint = So.Muted)
                    }
                    PlayerAction(label = "Queue", modifier = Modifier.weight(1f), onClick = onShowQueue) {
                        Icon(Icons.Filled.List, contentDescription = "Queue", tint = So.Muted)
                    }
                    PlayerAction(label = "Info", modifier = Modifier.weight(1f), onClick = { onShowAudioInfo(track) }) {
                        Icon(Icons.Filled.Info, contentDescription = "Audio info", tint = So.Muted)
                    }
                }

                Spacer(Modifier.height(12.dp))
                // ---------- the unmistakable Add to Playlist button ----------
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, So.Accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable { showAddToPlaylist = true },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = So.Accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Add to Playlist",
                        color = So.Accent,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}


/**
 * The C3c play/pause button: a 62 dp frosted-glass disc —
 * translucent dark (light in Light theme), a thin light border,
 * a plain glyph — with a SOFT PULSE while playing: two halo
 * rings in the accent tone at low opacity expanding in turn,
 * plus a gentle breathing scale. Paused = perfectly still.
 */
@Composable
private fun PlayPauseGlassButton(
    isPlaying: Boolean,
    animationsOn: Boolean = true,
    onClick: () -> Unit,
) {
    // v1.1.15 (audit P2): the pulse honours the same system
    // animator-scale verdict as the shuffle/repeat animations —
    // animations off system-wide means a still button.
    val pulsing = isPlaying && animationsOn
    val phase: Float
    val breathe: Float
    if (pulsing) {
        val transition = rememberInfiniteTransition(label = "playPulse")
        val p by transition.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(1800, easing = LinearEasing), RepeatMode.Restart,
            ),
            label = "pulsePhase",
        )
        val b by transition.animateFloat(
            initialValue = 1f, targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                tween(900, easing = LinearEasing), RepeatMode.Reverse,
            ),
            label = "pulseBreathe",
        )
        phase = p
        breathe = b
    } else {
        phase = 0f
        breathe = 1f
    }
    Box(contentAlignment = Alignment.Center) {
        if (pulsing) {
            listOf(phase, (phase + 0.5f) % 1f).forEach { p ->
                Box(
                    Modifier
                        .size(62.dp)
                        .graphicsLayer {
                            val s = 1f + 0.55f * p
                            scaleX = s
                            scaleY = s
                        }
                        .border(
                            2.dp, So.Accent.copy(alpha = (1f - p) * 0.28f),
                            CircleShape,
                        ),
                )
            }
        }
        Box(
            Modifier
                .size(62.dp)
                .graphicsLayer {
                    if (pulsing) {
                        scaleX = breathe
                        scaleY = breathe
                    }
                }
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    if (So.isDark) Color.Black.copy(alpha = 0.42f)
                    else Color.White.copy(alpha = 0.55f),
                )
                .border(1.dp, So.Text.copy(alpha = 0.28f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.animation.Crossfade(
                targetState = isPlaying,
                animationSpec = tween(150),
                label = "playPauseMorph",
            ) { playing ->
                Icon(
                    if (playing) PauseIcon else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = So.Text,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

/**
 * Edge-bleed artwork: the cover cropped to fill the whole art
 * zone. With no artwork, the placeholder follows the C3c mock —
 * the album name set large over a soft gradient.
 */
@Composable
private fun ArtworkFill(uri: String?, albumName: String = "") {
    val bmp = rememberArtwork(uri)
    Box(
        Modifier.fillMaxSize().background(So.Elevated),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(So.Elevated, So.Surface)),
                ),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 32.dp),
            ) {
                Icon(
                    MusicNoteIcon, contentDescription = null, tint = So.Muted,
                    modifier = Modifier.size(56.dp),
                )
                if (albumName.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        albumName,
                        color = So.Text.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * v1.1.22 Download glyph for the mic spot: the same filled
 * arrow-and-tray silhouette as the app's DownloadIcon, drawn
 * directly so the tap-drop, the thin progress line and the done
 * check can move without leaving the player's quiet language.
 */
@Composable
private fun DownloadStateIcon(
    state: SonoraLogic.DownloadIconState,
    progress: Int?,
    drop: Float,
    doneScale: Float,
) {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.minDimension / 24f
        fun px(v: Float): Float = v * unit
        fun py(v: Float): Float = v * unit
        val muted = So.Muted
        val accent = So.Accent
        if (state == SonoraLogic.DownloadIconState.DONE) {
            fun sx(v: Float): Float = 12f + (v - 12f) * doneScale
            fun sy(v: Float): Float = 12f + (v - 12f) * doneScale
            drawLine(
                color = accent,
                start = Offset(px(sx(7f)), py(sy(12.5f))),
                end = Offset(px(sx(11f)), py(sy(16.5f))),
                strokeWidth = 2f * unit,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = accent,
                start = Offset(px(sx(11f)), py(sy(16.5f))),
                end = Offset(px(sx(17.5f)), py(sy(7.5f))),
                strokeWidth = 2f * unit,
                cap = StrokeCap.Round,
            )
            drawRect(
                color = accent,
                topLeft = Offset(px(5f), py(18f)),
                size = Size(px(14f), py(2f)),
            )
        } else {
            val dy = drop * 2f
            val arrowColor = when (state) {
                SonoraLogic.DownloadIconState.DOWNLOADING -> muted.copy(alpha = 0.45f)
                SonoraLogic.DownloadIconState.WAITING_WIFI -> muted.copy(alpha = 0.6f)
                SonoraLogic.DownloadIconState.NOT_ALLOWED -> muted.copy(alpha = 0.35f)
                else -> muted
            }
            val arrow = Path().apply {
                moveTo(px(19f), py(9f + dy))
                lineTo(px(15f), py(9f + dy))
                lineTo(px(15f), py(3f + dy))
                lineTo(px(9f), py(3f + dy))
                lineTo(px(9f), py(9f + dy))
                lineTo(px(5f), py(9f + dy))
                lineTo(px(12f), py(16f + dy))
                close()
            }
            drawPath(arrow, color = arrowColor)
            drawRect(
                color = arrowColor,
                topLeft = Offset(px(5f), py(18f)),
                size = Size(px(14f), py(2f)),
            )
            if (state == SonoraLogic.DownloadIconState.DOWNLOADING ||
                state == SonoraLogic.DownloadIconState.WAITING_WIFI
            ) {
                drawRect(
                    color = muted.copy(alpha = 0.25f),
                    topLeft = Offset(px(5f), py(22.3f)),
                    size = Size(px(14f), py(1.2f)),
                )
                if (state == SonoraLogic.DownloadIconState.DOWNLOADING) {
                    drawRect(
                        color = accent,
                        topLeft = Offset(px(5f), py(22.3f)),
                        size = Size(px(14f * SonoraLogic.downloadProgressFraction(progress)), py(1.2f)),
                    )
                }
            }
        }
    }
}

/** One labelled cell of the quiet action row (icon over caption). */
@Composable
private fun PlayerAction(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) { content() }
        if (So.showPlayerActionLabels) {
            Spacer(Modifier.height(3.dp))
            Text(label, color = So.Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * The C3c timeline — leaf composable, and the ONLY place playback
 * progress is polled (250 ms, spec bug rule 1). A thin 3 dp line
 * (buffered portion as a subtle middle layer, played portion in
 * the accent at muted alpha) with a small thumb that grows while
 * scrubbing; elapsed time at the left and remaining at the right
 * on the row UNDER the line, as in the mock. Scrubbing semantics
 * are the long-standing ones: drag/tap updates a preview position,
 * and the seek itself lands on release (tap seeks immediately).
 */
@Composable
private fun SeekBarSection(controller: PlayerController) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val isPlaying by controller.isPlaying.collectAsState()

    LaunchedEffect(isPlaying) {
        while (true) {
            if (!dragging) {
                position = controller.currentPositionMs()
                duration = controller.durationMs()
                buffered = controller.bufferedPositionMs()
            }
            delay(250)
        }
    }
    val dur = if (duration > 0) duration else 1L
    val progress = (position.toFloat() / dur).coerceIn(0f, 1f)
    val shownFraction = if (dragging) dragFraction else progress
    val bufferedFraction = (buffered.toFloat() / dur).coerceIn(0f, 1f)
    val shownPos = if (dragging) (dragFraction * dur).toLong() else position
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.3f else 1f,
        animationSpec = tween(180),
        label = "thumbScale",
    )

    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(dur) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        controller.seekTo((f * dur).toLong())
                    }
                }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            controller.seekTo((dragFraction * dur).toLong())
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Base line.
            Box(
                Modifier.fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp)).background(So.Elevated),
            )
            // Buffered portion — subtle middle layer.
            if (bufferedFraction > 0f) {
                Box(
                    Modifier.fillMaxWidth(bufferedFraction).height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(So.Muted.copy(alpha = 0.45f)),
                )
            }
            // Played portion — the accent at muted alpha (mock C3c).
            Box(
                Modifier.fillMaxWidth(shownFraction).height(3.dp)
                    .clip(RoundedCornerShape(2.dp)).background(So.Accent.copy(alpha = 0.85f)),
            )
            // Small thumb riding the end of the played portion.
            Box(
                Modifier.fillMaxWidth(shownFraction).fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape)
                            .background(So.Accent.copy(alpha = 0.16f)),
                    )
                    Box(
                        Modifier.size(12.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(So.Text),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(
                SonoraLogic.formatDuration(shownPos),
                color = So.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "-" + SonoraLogic.formatDuration(dur - shownPos),
                color = So.Muted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Persistent mini player above the bottom bar. */
@Composable
fun MiniPlayer(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queue by controller.queue.collectAsState()
    val index by controller.currentIndex.collectAsState()
    val isPlaying by controller.isPlaying.collectAsState()
    val track = queue.getOrNull(index) ?: return

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    androidx.compose.runtime.LaunchedEffect(track.id, isPlaying) {
        position = controller.currentPositionMs()
        duration = controller.durationMs().coerceAtLeast(1L)
        while (isPlaying) {
            delay(500)
            position = controller.currentPositionMs()
            duration = controller.durationMs().coerceAtLeast(1L)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(shape)
            .background(So.Elevated)
            .border(0.75.dp, So.Border.copy(alpha = 0.6f), shape)
            .pointerInput(track.id, So.artworkSwipeEnabled) {
                if (!So.artworkSwipeEnabled) return@pointerInput
                // (E) Same fix as the artwork: absolute positions,
                // left = next, right = previous item immediately.
                var startX = 0f
                var lastX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        startX = offset.x
                        lastX = offset.x
                    },
                    onDragEnd = {
                        when (SonoraLogic.swipeAction(lastX - startX)) {
                            SonoraLogic.SwipeAction.NEXT -> controller.next()
                            SonoraLogic.SwipeAction.PREVIOUS -> controller.forcePreviousItem()
                            SonoraLogic.SwipeAction.NONE -> Unit
                        }
                    },
                ) { change, _ -> lastX = change.position.x }
            },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (So.showMiniPlayerArtwork) {
                Box(Modifier.clickable { onOpen() }) {
                    ArtworkImage(track.artworkUri, 44.dp)
                }
                Spacer(Modifier.padding(horizontal = 6.dp))
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                    .padding(vertical = 2.dp)
                    .clickable { onOpen() },
            ) {
                Text(
                    track.title, color = So.Text, maxLines = 1,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.basicMarquee(),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(track.artist, color = So.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { controller.togglePlayPause() }, modifier = Modifier.size(48.dp)) {
                androidx.compose.animation.Crossfade(
                    targetState = isPlaying,
                    animationSpec = tween(150),
                    label = "miniPlayPauseMorph",
                ) { playing ->
                    Icon(
                        if (playing) PauseIcon else Icons.Filled.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play", tint = So.Text,
                    )
                }
            }
            IconButton(onClick = { controller.next() }, modifier = Modifier.size(48.dp)) {
                Icon(SkipNextIcon, contentDescription = "Next track", tint = So.Text)
            }
        }
        if (So.miniPlayerProgress) {
            LinearProgressIndicator(
                progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = So.Accent,
                trackColor = So.Border.copy(alpha = 0.4f),
            )
        }
    }
}
