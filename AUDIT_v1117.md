# Sonora v1.1.17 (code 19) — Audit & Fix Record

Base: v1.1.16 (git 12d9b1d). Scope set by two user reports about
tapping a song in a playlist list: (1) "songs are getting time to
select" — tap-to-first-sound latency on streamed songs; (2) "no
animation effect coming and looking hard, not smooth" — the
selection moment had no feedback or motion. The v1.1.7 onConnect
fix is byte-untouched (the PlaybackService diff is one hunk at
player construction — the LoadControl — and contains no onConnect
or SessionCallback lines).

**Branch verdict folded in before delivery:** the karaoke speed
benchmark completed during this build — 30-second separation is
IMPOSSIBLE on this hardware class (fastest credible lighter
model UVR_MDXNET_1_9703: 6m44s for a 243 s song; the shipped
HQ_3: 7m30s; parallel chunk processes: zero gain + OOM). Per
the user's explicit standing rule ("if it is not possible in
30 seconds remove that option and give all bugs fixed stable
version"), karaoke is REMOVED COMPLETELY in this build — see
the removal section at the end. Workstreams A/B/C are unchanged.

## Workstream A — tap-to-play latency: the traced path

Tap path before this build, with the delay contributors named:

1. **Row tap → `SonoraUi.onPlay` → `refreshAllSaavnTracks` →
   `playQueue`.** Since v1.1.9, EVERY Saavn track in the tapped
   list was re-resolved over the network (concurrently, one
   `/api/songs/{id}` call each, 4 s timeout apiece) and
   `playQueue` was not called until the slowest call returned.
   A 20-song playlist tap therefore waited ~0.3–4 s on the mirror
   before the player was even told to start. **Dominant,
   always-paid contributor.**
2. **No LoadControl anywhere** → Media3's stock
   DefaultLoadControl: `bufferForPlaybackMs = 2_500`,
   `bufferForPlaybackAfterRebufferMs = 5_000` (video-sized).
   Even with a live URL in hand, first sound waited for 2.5 s of
   buffered audio.
3. **Single-item mode (gapless off / crossfade on):**
   `setSingleItemAndPlay` serially re-resolved the tapped Saavn
   track before `setMediaItem` — one more round trip on every
   start and skip.
4. Search taps (`onSearchPlay`) serially refreshed the tapped
   track before `playQueue` — same shape as (1), one track wide.

Fixes:

- **(a) Freshness-stamped URLs.** MusicRepository stamps every
  Saavn track it fetches (search, trending + chunks, album /
  playlist detail, context queues, refreshes) with its fetch
  time. `refreshStreamTrack` reuses a URL inside
  `SonoraLogic.STREAM_URL_FRESH_MS` (30 min — far inside the
  mirrors' observed signed-link lifetime of hours, far outside
  the "just fetched this list" case) with NO network call.
  Stamps are in-memory only: after process death a restored
  queue is unstamped and refreshes exactly as before. The
  v1.1.5 self-heal survives intact and is strengthened: the
  playback-error retry now uses a FORCED refresh
  (`refreshStreamTrack(force = true)` via the new
  `PlayerController.trackForceRefresher`), so a young-stamped
  link that dies anyway is still re-resolved, never skipped on.
- **(b) The tap no longer waits.** `onPlay` calls
  `controller.playQueue(tracks, index)` immediately with the
  list's own (stamped) URLs; the whole-queue refresh continues
  as a background pass whose results are applied by
  `PlayerController.applyRefreshedTracks` (queue entries updated;
  non-current gapless timeline items swapped in place; the
  playing item is never disturbed). `onSearchPlay` likewise
  plays first and extends the queue in the background. What
  serial resolution remains (single-item start on a genuinely
  stale track) is concurrent with nothing because it is the
  start — and (d) makes it rare.
- **(c) Fast-start LoadControl** (values live in SonoraLogic as
  the tested contract `BUFFER_*`): min 15_000 ms / max
  50_000 ms / **forPlayback 500 ms** / **afterRebuffer
  2_000 ms**. The start threshold is the latency lever; the
  15 s floor + 50 s ceiling keep mid-playback protection deep.
- **(d) Next-item pre-warm.** `PlayerController.prewarmNext`
  runs after every playQueue and every media-item transition:
  if the next queue item is a Saavn track the repository
  considers stale, it is re-resolved in the background and the
  queue entry (and, in gapless mode, the timeline item) is
  updated — so gapless prefetch and single-item starts find a
  live, freshly stamped link.
- **Proof instrument.** Every playQueue / playAt arms a tap
  mark (track id + uptime). The existing 250 ms snapshot poll
  discharges it into Diagnostics as
  `tap-to-sound: Nms for <id> (tap -> first sound)` the first
  tick the tapped track is playing past position 0. Readings
  round up to the next poll tick (≤250 ms overstatement) —
  stated here so the number is never oversold.

## Workstream B — selection smoothness

- **B1 (fixed): TrackRow gave no response to a press.** Rows now
  carry a MutableInteractionSource: a 0.98 press scale (120 ms,
  transform-only; rendered static when the system animator
  scale is 0, the FadeInSection rule) on top of the existing
  ripple indication.
- **B2 (fixed): no pending state.** `PlayerController` exposes
  `pendingTrackId`, armed synchronously at the tap (playQueue /
  playAt) and cleared when that track is heard playing, errors,
  is superseded, or its watchdog gives up. TrackRow's trailing
  status slot is now a FIXED 20 dp box in every state (empty /
  spinner / playing bars) with a 150 ms alpha crossfade between
  them — pending wins over current (a just-tapped row is both).
  Nothing in the row moves; only the slot's contents fade. The
  QueueSheet row shows the same spinner for playAt taps.
- **B3 (fixed): hero-size decodes for thumbnail rows.**
  `rememberArtwork` gains a small bucket (~192 px decode,
  "#s" cache key) used by every ArtworkImage under 100 dp
  (list rows, MiniPlayer); heroes keep the 720 px bucket.
  Scrolling a long list no longer pays full-size decodes or
  fills the 24 MB byte cache with hero bitmaps for thumbnails.
- **B4 (fixed): `tracks.indexOf(track)` inside row lambdas** —
  an O(n) scan per row at composition time on lists up to ~600
  rows. Songs / Album / Artist / Playlist detail lists now use
  `itemsIndexed` and pass the index directly. The local
  PlaylistDetailScreen's rows also gained the `animateItem()`
  parity the other detail screens already had.
- **B5 (checked): playing-state recomposition breadth.**
  `playingState()` collects queue + index + isPlaying at screen
  level; a play/pause flip recomposes the screen lambda, but
  TrackRow's parameters are all stable (@Immutable AudioTrack,
  booleans, strings) except the click lambdas, which capture the
  (stable) list instance — rows whose inputs didn't change are
  skipped by the compiler. The one genuinely wide input was the
  artwork decode cost, fixed by B3. No restructure warranted.
- **B6 (checked): MiniPlayer ↔ Now Playing motion** already
  exists (AnimatedContent fade + rise, v1.1.3/v1.1.12) and the
  MiniPlayer's play/pause morph is a 150 ms Crossfade; a list
  tap does not open Now Playing (by design), so the visible
  "selection moment" is the row + MiniPlayer update — B1/B2 are
  the fix for its hardness.

## Workstream C — full sweep (karaoke excluded from changes)

| # | Finding | Verdict |
|---|---|---|
| C1 | Tap gated on whole-queue network refresh | FIXED (A-a/A-b) |
| C2 | Stock video-sized buffer thresholds | FIXED (A-c) |
| C3 | No press feedback / no pending state on rows | FIXED (B1/B2) |
| C4 | 720 px decodes for 48 dp rows | FIXED (B3) |
| C5 | O(n) indexOf per row; missing animateItem parity | FIXED (B4) |
| C6 | QueueSheet taps showed no pending feedback | FIXED (B2) |
| C7 | Karaoke's urlRefresher flowed through the freshness gate (shared `refreshStreamTrack`) | MOOT — karaoke removed entirely by the branch verdict (see removal section); the shared gate itself stays for playback |
| C8 | Restored-queue refresh (MainActivity restore path) | CHECKED CLEAN — stamps cannot exist after process death, so the refresh behaves exactly as pre-v1.1.17 where it matters |
| C9 | onConnect / SessionCallback region | CHECKED CLEAN — zero diff lines |
| C10 | Theme discipline | CHECKED CLEAN — no hardcoded `Color(0x…)` anywhere under ui/ outside the theme files |
| C11 | Settings toggles | CHECKED CLEAN — consumers verified in the v1.1.12 sweep; no new toggles since; the karaoke storage/self-test entries are DELETED with the feature (removal section) |
| C12 | Nav stacks (v1.1.13), Home feed holders (v1.1.12), cache wipe + self-heal (v1.1.12) | CHECKED CLEAN — untouched by this build |
| C13 | EQ / DSP chain | CHECKED CLEAN — untouched |
| C14 | NowPlaying seek + position polls (250 ms, keyed by track) and MiniPlayer poll (500 ms) | CHECKED CLEAN |
| C15 | Search / Home rail rows | CHECKED — Search rows are TrackRows (pending wired); Home rail cards are navigation cards with ripple, not play rows |

## Tests

185 at the pre-verdict checkpoint (182 baseline + 3 new:
`streamUrlFresh_windowRules`, `tapToSoundMs_neverNegative`,
`bufferContract_startFastProtectionDeep`). The karaoke removal
then deleted the 17 karaoke-only tests (all of KaraokeMath's
surface) and added 2 removal-regression tests
(`playUriFor_cachedFileWins`, `playUriFor_noCacheFallsBackToTrackUri`)
→ **170/170**.

## Honest limits

- No device/emulator run (standing state): the tap-to-sound
  Diagnostics line on the user's phone is the proof of A; the
  network's own speed is not the app's to command — what the app
  controlled (refresh gating, buffer threshold) is what changed.
- The 30-minute freshness window is a judgement from observed
  mirror behaviour (links live for hours; the v1.1.5 corpse was
  hours old). If a mirror ever shortens link life below the
  window, the forced error-time refresh remains the net.
- A 500 ms start threshold can, on a very slow network, begin
  playback that rebuffers once early; the 15 s floor rebuilds
  protection within the first seconds of play.
- Tap-to-sound readings carry ≤250 ms of poll granularity.

## Karaoke removal (branch verdict, folded in pre-delivery)

Why: the benchmark's fastest credible model needs 6m44s to
separate a 243 s song on this hardware class — the user's
30-second bar is unreachable by ~13×, and his standing rule
named the consequence in advance. Removed end-to-end:

- **Player UI:** the mic button is gone from the quality-chip
  row (the row is chip-only, centred again); the karaoke
  lyrics band is gone. No lyrics UI remains in the player —
  the standalone-lyrics prohibition stands. (The lyrics ENGINE,
  LyricsRepository/LRCLIB, is untouched code with no player
  surface, per the v1.1.3 standing order; it was never karaoke
  code.)
- **Feature code deleted:** `data/KaraokeManager.kt`,
  `data/KaraokeEngine.kt`, `data/KaraokeIo.kt`,
  `data/KaraokeMath.kt`; the AppContainer manager + all wiring
  (urlRefresher, messageSink, playbackSnapshot feed,
  onActivationChanged); `SonoraUi.karaoke`; the
  KaraokeStorageSection and KaraokeSelfTest composables and
  their Settings items; the ONNX/UVR lines in the licenses
  dialog; the MicIcon glyph (its only consumer).
- **PlayerController:** `karaokeUriFor` deleted;
  `requestSourceSwap` / `swapCurrentItemSource` deleted (their
  only caller was karaoke); `mediaItem` URI selection is now
  `SonoraLogic.playUriFor(cachedUriFor(track), track.mediaUri)`
  — cache file, else the track's own URI — pinned by the two
  `playUriFor_*` regression tests.
- **Dependency:** ONNX Runtime removed — the AAR is out of the
  manual build's SONORA_AARS, the native-lib packaging block
  is out of build-sonora.sh, and the Gradle mirror drops
  `implementation(libs.onnxruntime.android)` + the version
  catalog entries. The APK ships no .so files again.
- **On-device leftovers:** first launch after upgrade deletes
  `filesDir/karaoke` (downloaded model + prepared songs +
  partials + work dirs) on an IO dispatcher, silently, with one
  Diagnostics line: `karaoke removed in v1.1.17: leftover
  karaoke data deleted, N bytes reclaimed`. One-time by
  construction — no code recreates the directory.
- **Kept, deliberately:** `PlaybackSnapshot` + its 250 ms poll
  (v1.1.16) — its original consumer was karaoke, but the same
  poll now discharges this build's tap-to-sound instrument and
  pending-row indicator, so it serves the player generally;
  its docs were rewritten to say so. The shuffle-twist /
  repeat-spin animations stay (separate user order, not
  karaoke). The word "karaoke" inside SonoraLogic's
  VERSION_WORDS stays: it is song-title dedupe vocabulary (a
  "Karaoke Version" release is a distinct version), unrelated
  to the feature.
- **Proof (measured on the shipped APK):** 26,736,890 B
  (v1.1.16) → **13,903,702 B** (−12,833,188 B). Zero `.so`
  entries in the APK; zero `onnx` strings and zero `Karaoke`
  class references across all three dex files — the only two
  "karaoke" strings in the APK are the cleanup log line and
  the directory-name literal it deletes. One trap found and
  fixed during the build: the manual pipeline's dex step
  globs `deps-sonora/classes/*.jar`, and a pre-extracted
  `onnxruntime-android-1.20.0.jar` there kept the ONNX Java
  classes in the first v1.1.17 APK despite the AAR removal —
  the jar and the cached AAR were deleted from deps-sonora
  and the APK rebuilt and re-proven.
  Source grep for `karaoke` after removal returns only:
  historical/removal documentation comments, the MainActivity
  cleanup block (which must name the directory it deletes),
  and the VERSION_WORDS entry above. Zero references to any
  deleted class remain.
