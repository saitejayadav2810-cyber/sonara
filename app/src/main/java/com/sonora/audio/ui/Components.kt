package com.sonora.audio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonora.audio.data.AudioTrack
import com.sonora.audio.data.SonoraLogic
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v1.1.12 (sweep): the v1.1.9 Modifier.sonoraSafeArea() helper is
 * REMOVED — it had no call sites left. Since v1.1.10 every root
 * screen (Now Playing and EQ included) renders INSIDE the
 * MainActivity Scaffold, whose padding supplies the system-bar
 * insets uniformly; sheets/dialogs handle their own.
 */

/**
 * In-memory artwork cache (content:// album art + remote https art).
 * v1.1.9 (AUDIT P1-9): BYTE-bounded — 24 MB by bitmap byte count.
 * The old entry-count bound (48) let 48 full-resolution covers
 * (several MB each) sit in memory at once.
 */
object ArtworkCache {
    private const val MAX_BYTES = 24 * 1024 * 1024
    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) { cache.put(key, bmp) }
    /** Live readout for Settings → Storage (entries currently held in memory). */
    fun entryCount(): Int = cache.snapshot().size
    fun clear() { cache.evictAll() }
}

/**
 * v1.1.9 (AUDIT P1-9): decode with bounds — read the image size
 * first, then decode at a power-of-two sample so the longest side
 * lands near 720 px (the largest any UI surface shows). A 4000 px
 * embedded cover no longer decodes at full size.
 *
 * v1.1.17 (Workstream B): TWO decode buckets. A 48 dp list row was
 * decoding (and holding) the same ~720 px bitmap as the 200 dp
 * detail hero — while flinging a 600-row playlist, every newly
 * visible row paid a full-size decode on the IO pool and the byte
 * cache filled with hero-sized bitmaps for thumbnails. Small
 * surfaces now decode to ~192 px (48 dp at 4x density, generous)
 * under a "#s" cache key; heroes keep the 720 px bucket under the
 * plain key, so existing cache behaviour there is unchanged.
 */
private fun decodeSampled(bytes: ByteArray, maxDim: Int = 720): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = SonoraLogic.artworkSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

@Composable
fun rememberArtwork(uri: String?, large: Boolean = true): Bitmap? {
    val context = LocalContext.current
    val cacheKey = if (large) uri else uri?.let { "$it#s" }
    val state = produceState<Bitmap?>(
        initialValue = cacheKey?.let { ArtworkCache.get(it) },
        uri, large,
    ) {
        if (uri == null || cacheKey == null) { value = null; return@produceState }
        ArtworkCache.get(cacheKey)?.let { value = it; return@produceState }
        value = withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val bytes = if (uri.startsWith("http")) {
                    conn = (URL(uri).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                    }
                    conn.inputStream.use { it.readBytes() }
                } else {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                        it.readBytes()
                    }
                }
                val bmp = bytes?.let { decodeSampled(it, if (large) 720 else 192) }
                if (bmp != null) ArtworkCache.put(cacheKey, bmp)
                bmp
            } catch (_: Throwable) {
                null
            } finally {
                conn?.disconnect()
            }
        }
    }
    return state.value
}

@Composable
fun ArtworkImage(uri: String?, size: Dp, corner: Dp = 8.dp, modifier: Modifier = Modifier) {
    // v1.1.17: surfaces under 100 dp (list rows, the MiniPlayer)
    // use the small decode bucket; covers and heroes stay large.
    val bmp = rememberArtwork(uri, large = size >= 100.dp)
    val shape = RoundedCornerShape(
        SonoraLogic.artworkCornerDp(So.artworkShape, size.value, corner.value).dp,
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(So.Elevated),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Icon(
                MusicNoteIcon, contentDescription = null, tint = So.Muted,
                modifier = Modifier.size(size / 2),
            )
        }
    }
}

/**
 * v1.1.11: the app's ONE card-grid geometry. Every card grid uses
 * [PagePadding] on BOTH page edges and [ColumnSpacing] between
 * columns, and every grid card's artwork fills its cell exactly
 * (see [ArtworkImageFill]) — so a grid's left edge, right edge and
 * centre gutter are identical on every page.
 *
 * Root cause of the v1.1.10 misalignment the user screenshotted:
 * the grid's own padding WAS symmetric, but the card artwork was a
 * FIXED 160 dp [ArtworkImage] left-anchored inside cells ~184 dp
 * wide — each card stopped ~24 dp short of its cell's right edge,
 * the void doubled in the right column, and the whole grid read as
 * shifted left (on a 360 dp phone the 160 dp art overflowed its
 * 158 dp cell instead). Fixed-size artwork never belongs in a grid
 * cell; fill-width square artwork does.
 */
object GridSpec {
    val PagePadding = 16.dp
    val ColumnSpacing = 12.dp
    val RowSpacing = 16.dp
    const val COLUMNS = 2
}

/** Square artwork that fills its container's width (grid cells). */
@Composable
fun ArtworkImageFill(uri: String?, corner: Dp = 12.dp, modifier: Modifier = Modifier) {
    val bmp = rememberArtwork(uri)
    val shape = when (So.artworkShape) {
        "square" -> RoundedCornerShape(0.dp)
        "circle" -> androidx.compose.foundation.shape.CircleShape
        else -> RoundedCornerShape(corner)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(shape)
            .background(So.Elevated),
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
            Icon(
                MusicNoteIcon, contentDescription = null, tint = So.Muted,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}

/**
 * v1.1.4: one-shot enter transition for pushed screens (album /
 * artist / playlist detail, trending, local search): fade in with
 * a slight rise, 220 ms, no overshoot. Applied to the screen root;
 * the state-driven swap back out stays instant (the screens are
 * state branches, not a nav stack — an exit animation would need
 * the branch kept alive past its state clearing).
 */
@Composable
fun Modifier.screenEnter(): Modifier {
    val context = LocalContext.current
    val systemAnimationsOn = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    val motion = SonoraLogic.motionDurations(So.motionMode, systemAnimationsOn)
    val progress = remember { Animatable(if (motion.enterMs == 0) 1f else 0f) }
    LaunchedEffect(motion.enterMs) {
        if (motion.enterMs > 0) progress.animateTo(1f, tween(motion.enterMs))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 40f
    }
}

/**
 * v1.1.4: (current track id, isPlaying) collected from the
 * controller — song lists pass these to TrackRow so the playing
 * row is visibly marked (see [PlayingIndicator]).
 */
@Composable
fun SonoraUi.playingState(): Pair<String?, Boolean> {
    val queue by controller.queue.collectAsState()
    val index by controller.currentIndex.collectAsState()
    val playing by controller.isPlaying.collectAsState()
    return queue.getOrNull(index)?.id to playing
}

/**
 * v1.1.17 (Workstream B): the id of the track whose start is
 * pending (tapped, not yet sounding) — collected separately from
 * [playingState] so screens can hand TrackRow its isPending flag
 * without widening the existing destructured pair's call sites.
 */
@Composable
fun SonoraUi.pendingState(): String? {
    val pending by controller.pendingTrackId.collectAsState()
    return pending
}

/**
 * v1.1.9 (user order): the per-row format badge ("M4A • 320 kbps")
 * is REMOVED from track rows app-wide — the format/quality readout
 * lives ONLY on the Now Playing player (its quality chip) and in
 * the Audio Info dialog. The FormatBadge composable that TrackRow
 * rendered is deleted; SonoraLogic.formatBadge remains for the
 * player's chip.
 */

/**
 * v1.1.4: the currently-playing row indicator — three equalizer
 * bars that dance while playback runs and rest at mid-height when
 * the current track is paused. (v1.1.3's TrackRow had an isCurrent
 * flag no caller ever passed, so lists gave no sign of what was
 * playing; callers now wire it from the controller state.)
 */
@Composable
fun PlayingIndicator(playing: Boolean, modifier: Modifier = Modifier) {
    val fractions = listOf(0.45f, 0.95f, 0.65f)
    val delays = listOf(0, 130, 260)
    val animatedFractions = if (playing) {
        val transition = rememberInfiniteTransition(label = "playingBars")
        fractions.mapIndexed { i, peak ->
            val anim by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = peak,
                animationSpec = infiniteRepeatable(
                    tween(durationMillis = 420, delayMillis = delays[i]),
                    RepeatMode.Reverse,
                ),
                label = "bar$i",
            )
            anim
        }
    } else {
        listOf(0.35f, 0.6f, 0.45f)
    }
    Row(
        modifier = modifier.height(16.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        animatedFractions.forEach { fraction ->
            Box(
                Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .graphicsLayer {
                        scaleY = fraction
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(2.dp))
                    .background(So.Accent),
            )
        }
    }
}

/** The three states of a row's trailing status slot (v1.1.17). */
private enum class RowStatus { NONE, PENDING, PLAYING }

@Composable
fun TrackRow(
    track: AudioTrack,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isPending: Boolean = false,
    isFavorite: Boolean = false,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // v1.1.17 (Workstream B): the selection moment. Before this
    // build a tap produced NO visible change until sound started
    // seconds later — the "hard, not smooth" report. Now:
    //  - the row answers the press itself with a small scale dip
    //    (transform only, 120 ms; skipped entirely when the system
    //    animator scale is 0, matching FadeInSection's rule);
    //  - the tapped row immediately carries a pending spinner in
    //    its status slot, which crossfades into the playing bars
    //    when the sound lands (PlayerController.pendingTrackId).
    val context = LocalContext.current
    val systemAnimationsOn = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    val animationsOn = SonoraLogic.motionDurations(So.motionMode, systemAnimationsOn).enterMs > 0
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && animationsOn) 0.98f else 1f,
        animationSpec = androidx.compose.animation.core.tween(120),
        label = "rowPressScale",
    )
    // Pending wins over current: a just-tapped row is BOTH (the
    // controller moves the index at the tap), and until its sound
    // lands the spinner is the truthful state; the bars take over
    // the moment the pending flag clears.
    val status = when {
        isPending -> RowStatus.PENDING
        isCurrent -> RowStatus.PLAYING
        else -> RowStatus.NONE
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) So.Accent.copy(alpha = 0.09f) else Color.Transparent)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = if (So.compactLists) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(track.artworkUri, if (So.compactLists) 40.dp else 48.dp)
        Spacer(Modifier.width(if (So.compactLists) 10.dp else 12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrent) So.Accent else So.Text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val subtitleParts = buildList {
                if (So.showArtistInLists) add(track.artist)
                if (So.showDurationInLists) add(SonoraLogic.formatDuration(track.durationMs))
            }
            if (subtitleParts.isNotEmpty()) {
                Text(
                    subtitleParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = So.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The status slot is ALWAYS 20 dp wide — empty, spinner or
        // bars — so a state change is a pure alpha crossfade inside
        // a fixed box: nothing else in the row ever moves, and the
        // trailing icons stay aligned down the whole list.
        androidx.compose.animation.AnimatedContent(
            targetState = status,
            transitionSpec = {
                if (animationsOn) {
                    androidx.compose.animation.fadeIn(
                        androidx.compose.animation.core.tween(150),
                    ) togetherWith androidx.compose.animation.fadeOut(
                        androidx.compose.animation.core.tween(150),
                    )
                } else {
                    androidx.compose.animation.EnterTransition.None togetherWith
                        androidx.compose.animation.ExitTransition.None
                }
            },
            label = "rowStatus",
        ) { s ->
            Box(
                Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (s) {
                    RowStatus.PENDING ->
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = So.Accent,
                            strokeWidth = 2.dp,
                        )
                    RowStatus.PLAYING -> PlayingIndicator(playing = isPlaying)
                    RowStatus.NONE -> Unit
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (isFavorite) {
            Text("♥", color = So.Accent, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(4.dp))
        }
        // v1.1.3: lossless-twin marker, set only when the search layer
        // proved a lossy duplicate of this song exists in the results.
        if (track.hiResFlac) {
            Text(
                "Hi-Res FLAC",
                style = MaterialTheme.typography.labelSmall,
                color = So.OnAccent,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(So.Accent)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        // v1.1.9: no format badge on rows (see the note above) —
        // every TrackRow surface (Search, Library tabs + details,
        // Home search, Trending, Offline) is badge-free now.
        IconButton(onClick = onOptions, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${track.title}", tint = So.Muted)
        }
    }
}

/** Skeleton placeholder mirroring real content geometry (no spinners). */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier, height: Dp = 56.dp) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f, targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmerAlpha",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(So.Elevated.copy(alpha = alpha)),
    )
}

@Composable
fun ShimmerList(count: Int = 5) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(count) { ShimmerBox() }
    }
}

/** Illustrated empty / permission / error state — never a blank screen. */
@Composable
fun EmptyErrorState(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(HeadphonesIcon, contentDescription = null, tint = So.Accent, modifier = Modifier.size(64.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = So.Text, fontWeight = FontWeight.Bold)
        Text(message, style = MaterialTheme.typography.bodySmall, color = So.Muted)
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = So.Accent, contentColor = So.OnAccent),
            ) { Text(actionLabel) }
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        color = So.Text,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

/**
 * v1.1.12 (ITEM 3): content fades in ONCE when it first appears
 * (a Home feed section the moment its data lands) instead of
 * popping in. Alpha only — the enter transition carries no size
 * animation, so nothing in the layout moves — and the content
 * renders instantly, unwrapped, when the system animator
 * duration scale is 0 (user animations off).
 */
@Composable
fun FadeInSection(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val animationsOn = androidx.compose.runtime.remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    if (!animationsOn) {
        content()
        return
    }
    val state = androidx.compose.runtime.remember {
        androidx.compose.animation.core.MutableTransitionState(false)
    }
    state.targetState = true
    androidx.compose.animation.AnimatedVisibility(
        visibleState = state,
        enter = androidx.compose.animation.fadeIn(tween(250)),
    ) { content() }
}
