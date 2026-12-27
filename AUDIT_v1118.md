# Sonora v1.1.18 — build audit (versionCode 20)

Seven workstreams in one build, all user-ordered 24 Nov 2026:
A Adaptive Hearing + Tone (Samsung mirror) · B rapid-tap playback
stuck fix · C Name Badge spacing fix + options · D Home
suggestion languages · E Previous always goes to the previous
song · F Search-play queue regression · G full cross-version
regression audit. Plus the mid-build scope change: the
**Bass & Stage card is removed**.

Gates: unit tests **201/201** (170 baseline − 1 deleted crossfeed
test + 32 new); build clean; aapt2 badging `com.sonora.audio`
versionCode **20** / versionName **1.1.18**, targetSdk 34;
apksigner SHA-256
`29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`
(the standing debug signer); zipalign `-c -p 4` OK; APK
**13,973,334 bytes**. Dex proof: zero `.so`, zero `onnx`/`ONNX`/
`Karaoke` strings (the only two `karaoke` strings are the
directory name and the v1.1.17 leftover-cleanup log line, both
required), the `playerCommands=` onConnect tripwire present, and
`JioSaavn` appears only in the two Settings → Online Sources
strings. Not device-tested — the user's phone is the test device
(emulator route closed by his order).

---

## Workstream A — Adaptive Hearing + Tone (Samsung mirror)

### Design
Approved screen-first by the user, in the app's own EQ3 Cards
language. EqualizerScreen card order is now: **Equalizer**
(untouched) → **Adaptive Hearing** (new) → **Tone** (new) →
**Protection** → **Output**. The hearing test is a new screen in
the same visual language, opened from the card's button, Back
returns to EQ.

### Hearing-layer design
- Profile math is pure (`DspLogic`, fully unit-tested):
  thresholds per ear per frequency → lift(f) = clamp(threshold(f)
  − best threshold of that ear, 0, **12 dB**); smoothing limits
  adjacent steps to **6 dB** (two gradient-limit passes,
  reductions only). Test-printed sanity: an isolated unheard
  spike yields lifts `[0,0,0,0,0,0,6.0]` (smoothed, not 12); a
  broad loss reaches the 12 dB cap and never exceeds it.
- Lifts are interpolated (log-frequency) onto the 10 EQ band
  centres per ear (`hearingBandGains`), then Clear/Soft is
  applied (`hearingProfileBandGains`, total still clamped to
  12 dB).
- DSP: a **separate per-channel biquad cascade** (`EqChain` per
  channel, run via `processNoClip`) sits UNDER the 10-band EQ in
  `SonoraAudioProcessor`. Chain order: **hearing → tone → 10-band
  EQ → stereo stage (balance/limiter) → soft clip**. The existing
  stereo-linked EQ cascade is undisturbed. Profile off/absent =
  all-zero gains = identity, and the processor's fast path still
  skips the whole chain when everything is neutral. On a mono
  stream the single channel receives the two ears' average gains
  (documented choice — there is no second channel to correct).
  DSP bypass and bit-perfect still bypass everything.
- Persistence: per route, exactly like EQ state (SettingsStore
  keys `hearing_<route>_*` with an un-suffixed mirror so a profile
  is never "lost" on a first route switch; DspRuntime
  load/persist). Stored: on/off, source, both ears' lifts + band
  gains, Clear/Soft, the test slot's own lifts + test date, both
  Tone dials. Route changes reload the hearing state
  (AudioRouteMonitor). The hearing layer is independent of the EQ
  master toggle — like Adapt Sound sitting under SoundAlive.

### Tone-generation mechanism (the choice)
Beeps are generated WAVs (`DspLogic.hearingToneWavBytes`: stereo
16-bit, sine in ONE channel only, the other channel exactly
silent, peak = 0.5 × 10^(dB/20), 40 ms raised-cosine fades) played
through a **dedicated `android.media.MediaPlayer`**
(`HearingTonePlayer`), written to `cacheDir/hearing_beep.wav`.
NOT through the ExoPlayer/session player, deliberately:
(1) the test must never hijack the user's queue; (2) beeps must
be RAW — the session player's sink carries the DSP chain (EQ and
the hearing layer itself), so a beep routed there would measure
the chain, not the ears. Per-channel control is exact (the silent
channel is all-zero samples — unit-tested), the hard cap is the
0.5 peak at the loudest step, every frequency starts at the
quietest step (−50 dB), and fades prevent clicks.

### Samsung behaviour mirror
Researched against Samsung's documented Adapt Sound + SoundAlive
behaviour (24 Nov 2026) and mirrored:

| Samsung behaviour | Mirror in Sonora |
|---|---|
| Discrete beeps, one ear at a time, ascending levels, hear-it / can't-hear-it per beep | Identical flow: left ear fully, then right; per frequency an 11-step ascending series (5 dB steps from −50 dB); two buttons; first "I hear it" records the threshold; loudest unheard = maximum threshold |
| Progress shown to 100% across the test | Percentage + progress bar over all 14 ear/frequency pairs |
| Per-ear equalizer curve builds during the test | Live per-ear curve on the test screen, updated from the answers so far (unmeasured frequencies borrow the best measured threshold, lift 0) |
| Profile compensates frequencies where hearing is weaker, per ear independently | Relative-compensation math (best-threshold reference, ≤ +12 dB cap, smoothing) — Samsung's stated model |
| Preview: personalised vs original sound | The card's profile switch IS the A/B ("Personalized — applies under your EQ" / "Original — profile off", live against the playing song); the test-result screen additionally carries explicit Personalized/Original chips driving the same state |
| Clear / Soft preference per profile | Two FilterChips on the card: Clear = +2 dB tilt reaching full at 16 kHz (0 at ≤ 4 kHz), Soft = the inverse; stored with the profile |
| Age presets: Under 30 high lift; 30–60 mid+high; Over 60 broad rising | Same shapes as data (both ears equal): Under 30 rises to +4 dB at 8 kHz with flat lows/mids; 30–60 reaches +3 dB mids and +6 dB highs; Over 60 starts at +3 dB lows and rises to +8 dB highs |
| SoundAlive Bass–Treble = ONE balance dial | Tone row 1: one tilt axis pivoting ~900 Hz, max ±8 dB at the extremes, slider −50..+50, readout "Bass +3" / "Treble +2" / "Balanced" |
| SoundAlive Instrument–Vocal = second balance dial | Tone row 2: presence bell ~1 kHz (300 Hz–3.4 kHz region), max ±6 dB lift toward Vocal, −6 dB scoop toward Instrument |

**Deliberate deviations (2):**
1. **No "preferred ear for phone calls" step** — Samsung asks it
   at the end of the Adapt Sound test; Sonora is media-only, so
   the step is skipped.
2. **Clear/Soft as two chips with an off state** (3-state:
   Clear / None / Soft) rather than a Samsung-style selector —
   simpler, same effect, documented here per the brief.

Also: the Preview A/B conflation — the card's profile switch
doubles as the preview toggle (per the brief's "keep it simple"
instruction); the result screen has dedicated chips as well.

### Bass & Stage removal (scope change)
- The card is deleted from EqualizerScreen; `StageSlider` with
  it. Card order: Equalizer / Adaptive Hearing / Tone /
  Protection / Output.
- DspRuntime defaults pin bassBoost/virtualizer/crossfeed to 0
  and ignore stored values. **One-time migration** on first
  v1.1.18 launch (flag `bassStageMigratedV1118`): persisted
  `eqBassBoost` / `eqVirtualizer` / `eqCrossfeed` are zeroed and
  Diagnostics logs **"bass & stage removed in v1.1.18: controls
  zeroed"** (string verified in dex).
- DSP: crossfeed processing is REMOVED from `StereoStage`
  (signature is now `(sampleRate, balance, limiterEnabled)`);
  the BassBoost/Virtualizer audiofx objects are REMOVED from
  PlaybackService (LoudnessEnhancer stays, attached but disabled
  by design, as before). The Tone card's Bass shelf is a
  different control and stays.
- `EqPreset` keeps its bassBoost/virtualizer fields for file
  compatibility; `presetState()` now always applies them as 0 —
  presets can no longer resurrect the removed effects (the
  updated unit test pins this).

---

## Workstream B — rapid-tap playback stuck bug

User report (v1.1.17): tapping Next continuously, or any play
option continuously, leaves the app stuck with play pausing;
restart fixes it.

### Per-suspect verdicts
- **(a) Overlapping play/skip commands racing — CONFIRMED
  (partial).** next/previous/playAt/playQueue issued controller
  commands synchronously per tap with no coalescing or
  single-flight: a 10-tap burst was 10 independent seeks racing
  one player.
- **(b) Per-start background work piling up — CONFIRMED, two
  concrete piles.** (i) onPlay's background URL refresh launched
  per tap, never cancelled and not generation-guarded;
  `applyRefreshedTracks` then `replaceMediaItem`'d items of
  whatever queue was live — including the item currently loading
  — restarting loads and saturating the mirror/OkHttp path.
  (ii) Strongest single candidate: the **error-retry coroutine
  was unguarded fire-and-forget** — after a seconds-long forced
  refresh it fell through to `skipAfterError()` and issued ghost
  transport commands long after the user had moved on. Ghost
  commands from superseded taps are exactly "stuck/pausing,
  restart fixes it" (they die with the process).
- **(c) Watchdog fighting the user — PARTIALLY CONFIRMED.** The
  watchdog was generation-guarded, but `onMediaItemTransition`
  never fed anything it read: an auto-advance or error-skip
  inside the 2.5 s window left an index mismatch → RECOVER →
  teardown + replay of the original tap, mid-storm.
- **(d) 250 ms PlaybackSnapshot poll — CLEARED.** It issues no
  player commands; it cannot pause playback. (It stays — it is
  the tap-to-sound instrument.)
- **(e) ExoPlayer left in a bad state — CONTRIBUTING,
  app-induced.** Repeated setMediaItems storms + replaceMediaItem
  on the in-flight item + ghost commands kept the player
  perpetually restarting loads. No player recreation needed once
  the command discipline lands.

### Fix properties and where they live
- **Coalescing** (`SonoraLogic.BurstGate` + `burstLandingIndex`,
  pure and unit-tested; driven from `PlayerController.
  requestStep` / `requestAbsolute` / `scheduleBurstDispatch`):
  leading intent dispatches immediately; intents inside the
  250 ms window collapse into ONE trailing dispatch to the
  accumulated landing index. Gapless ±1 dispatches use the legacy
  per-item seeks (Media3 treats REPEAT_MODE_ONE as off for manual
  seeks, verified); multi-step/single-mode dispatches seek
  straight to the landing index. Gapless+shuffle bypasses the
  gate (ExoPlayer owns shuffle order). Diagnostics logs
  **"transport burst: N commands -> M dispatches (K coalesced),
  target index X"** for bursts (dex-verified).
- **Cancellation of stale work**: a queue generation counter
  (bumped by every queue change) now guards the background URL
  refresh (`applyRefreshedTracks` drops stale generations with a
  log line; onPlay cancels the previous refresh job outright),
  prewarmNext (never replaces the now-current item), the Search
  queue extension, and the error retry — which is now a tracked
  job that stands down with a log line when superseded instead
  of falling through to a ghost skip.
- **Watchdog stand-down** (`watchdogVerdict` gained
  `msSinceLastCommand` + `transitionsSinceArm` gates, old tests
  compile unchanged): any transition since the tap, or a user
  command inside the 3 s quiet window, forces OK. It now acts
  only on a genuinely dead controller with no recent command.
  A "watchdog: standing down" Diagnostics line records the gate
  firing.
- **Settle self-check**: 1.5 s after commands settle, if the
  player is IDLE with media loaded and playWhenReady intent, the
  controller re-issues prepare+play ONCE, logged ("settle check:
  player still IDLE 1.5s after commands settled — re-issuing
  prepare+play once"). No path should leave the player
  paused-stuck after a burst.

---

## Workstream C — Name Badge

### The spacing mechanism (found)
The badge rendered each letter as its own `Text` whose
`TextStyle.letterSpacing` was set from the config. Compose
applies `letterSpacing` as advance AFTER every glyph — including
the LAST letter of the badge and the last letter before each
word space. Consequences: the badge always carried a dead
trailing gap (so it sat off-centre and the gap grew with the
slider), and spacing doubled up visually around word spaces.
The slider value was stored and read correctly; the APPLICATION
was wrong.

### The fix
`letterSpacing` is removed from all badge TextStyles. Spacing is
now realised as explicit `Spacer`s inserted only where
`SonoraLogic.badgeHasGapAfter(text, i)` is true — between two
letters of the same word, never after the last letter, never
beside a space (unit-tested table). The saved value is preserved
unchanged (applied as dp; identical to sp at font scale 1.0).
Same composable drives the Settings preview and Home, in every
colour mode and animation.

### New options (defaults = the exact v1.1.9 M2 look)
Text case (As typed / UPPERCASE / lowercase / Capitalize);
rainbow palettes Classic / Neon / Pastel / Fire / Ocean (data
tables, 7 colours each, dark + light) + Reverse toggle; gradient
direction (Horizontal / Vertical / Diagonal — vertical/diagonal
are per-letter brushes, since a one-line badge has no vertical
extent across letters) + the existing two 12-swatch pickers;
outline letters (true stroke via `TextStyle.drawStyle`) + width;
drop shadow (offset solid duplicate, independent of glow) +
strength; Home alignment Left / Centre / Right; underline
(Rainbow mode: a horizontal brush through the letters' own
colours — feasible and done; other modes solid/gradient);
opacity; Bounce and Shimmer animations under the same speed
control. Pure parts unit-tested (case transform, palette tables
+ reverse, gradient stops, gap table, bounce/shimmer curves);
the shipped-M2 default tests stay green.

---

## Workstream D — suggestion languages on Home

- **Placement (locked by the user from a composite on his own
  screenshot)**: a horizontally scrollable row of compact chips
  between the header and "Your playlists" — hand-rolled chips in
  the app's FilterChip language (selected = So.Accent fill +
  So.OnAccent label; unselected = So.Elevated + border + So.Text)
  at the locked compact size: 30 dp tall, 13 sp labels, 8 dp
  radius, so six languages fit a ~360 dp width and the seventh
  (Punjabi) cuts at the edge as the scroll cue. Spacing per his
  refinement: ~4 dp under the "Sonora Audio" subtitle, the normal
  section gap below the row.
- Order: Telugu, Hindi, Tamil, English, Malayalam, Kannada,
  Punjabi. Default Telugu; persisted as `suggestion_language`;
  a switch logs "suggestions language -> <Language>" once.
- **What follows the language**: the trending carousel (title
  "<Language> Trending Songs") + its See-all page; the movie
  playlists row ("<Language> Movie Playlists") + the All
  Playlists browse (By God / Era / Type / Mood pages and
  See-alls). All queries are re-templated from ONE source of
  truth (`SonoraLogic.SuggestionLanguage` + `languageQuery`):
  stored templates keep their Telugu forms and the leading term
  is swapped, so **Telugu output is byte-identical to the
  pre-v1.1.18 queries** (unit-tested across moods, categories,
  trending and playlist query sets, and the Archive Lucene
  query). The slot-less "tollywood hits" phrasing serves Telugu
  only (Tollywood IS the Telugu industry) and drops out for
  other languages rather than returning Telugu results under a
  Hindi label. Categories returning zero for a language stay
  hidden (the standing no-empty rule).
- **Feed state**: the v1.1.12 stamp now includes the language
  (`SonoraLogic.homeFeedStamp`, unit-tested). Feeds are cached
  PER LANGUAGE in the holder: switching back renders instantly,
  no empty flash, no refetch; pull-to-refresh refreshes the
  CURRENT language; a fetch superseded mid-flight drops its
  result and cannot poison another language's stamps.
- **Empty honesty**: if a language settles with no trending AND
  no playlist/mood/browse content, one quiet line replaces the
  suggestion sections: "No suggestions found for <Language> yet".
  Section headers never render empty.
- **Deliberately NOT affected**: Your Playlists, Recently Played,
  Most Played, Liked Songs, Library/local content, the player —
  and Search (its behaviour, including the v1.1.9 playback rule
  as repaired by Workstream F, does not re-aim at the chips; the
  Search queue's trending tail is the Home feed of the SELECTED
  language because that feed is defined as "the current trending
  list" — see F).

---

## Workstream E — Previous always goes to the previous song

Deliberate departure from the Media3/Spotify 3-second convention,
at the user's order: mid-song Previous restarts the song under
the stock rule; he calls that a bug, and his preference governs.

- **App surfaces** (full player, mini player, swipe):
  `PlayerController.previous()` is always-item. The single-mode
  restart rule inside `requestStep` is DELETED (the parameter is
  gone). Gapless uses `seekToPreviousMediaItem`; single-mode
  steps via the existing `previousItemIndex` decision (already
  unit-tested); bursts coalesce through Workstream B's gate, so
  rapid Previous taps collapse to the final target.
- **Session surfaces** (notification, headset/Bluetooth): these
  reach the player through the MediaSession and would otherwise
  invoke ExoPlayer's stock `seekToPrevious()` (3-second rule).
  The session now sits on a **ForwardingPlayer** whose
  `seekToPrevious()` delegates to `seekToPreviousMediaItem()` —
  no surface can restart the current song on a Previous press.
  The raw player stays unwrapped for everything internal. (In
  single-item mode the notification's pinned custom buttons
  already routed through `previous()`; they now inherit the same
  rule.)
- **Queue edge (chosen, consistent with the app's repeat model)**:
  Previous on the FIRST song wraps to the last song only under
  repeat-all; otherwise it restarts that first song (there is
  nothing before it). This matches `forcePreviousItem`'s
  long-standing edge rule and ExoPlayer's own
  seekToPreviousMediaItem semantics under the repeat modes.
- Diagnostics: each Previous press logs "previous pressed:
  always-item rule (index N)" (dex-verified).

---

## Workstream F — Search-play queue regression

### The mechanism (found)
The v1.1.9 rule (Search tap → [tapped] + trending) was wired —
but the trending it consulted was **a fresh, per-tap re-fetch**
(`MusicRepository.trendingQueueExcluding`: chunks 0–3 from the
mirrors, uncached, independent of the loaded Home feed). Any
emptiness in that fetch — a slow or failing mirror at that
moment — silently degraded to `searchContextQueue`, whose
SAME_QUERY/ARTIST context IS the same-source songs for the
user's search query: **the next song came from the search
results**, exactly his report. Two aggravating defects: neither
branch logged anything (only exceptions did), so the fallback
was invisible in Diagnostics; and `replaceQueueKeepingCurrent`
could refuse a swap silently (plan mismatch / dead controller
returned without a log).

### The fix
- The queue tail is now **the CURRENT Home trending feed** —
  `homeFeeds.teluguTrending`, the same list Home shows for the
  selected suggestion language (Workstream D). Holder first; if
  it is still loading, the extension awaits it briefly (up to
  3 s in 250 ms polls); only then does it spend ONE real load
  attempt (the carousel fetch). The fallback fires ONLY when
  trending is genuinely empty after that attempt.
- Queue construction is pure and unit-tested
  (`SonoraLogic.searchPlayQueue`): [tapped] + trending in order,
  tapped removed from the tail by id AND by content (no twin
  duplicates), trending's internal dupes collapsed, null on
  empty trending (the fallback signal).
- `trendingQueueExcluding` is **removed** — there is no longer a
  second, divergent trending path for Search to fall into.
- One Diagnostics line per Search play names the branch:
  "search play: queue = tapped + N trending (<Language>)" or
  "search play: FALLBACK search context (trending empty)"
  (dex-verified). The context-swap refusal in
  `replaceQueueKeepingCurrent` now logs too.

---

## Workstream G — cross-version regression checklist

Every locked behaviour from AUDIT_v119 / AUDIT_v1115 /
AUDIT_v1117 / FIXLIST_v113 / FIXLIST_v118 / BUILD_PLAN / MEMORY
re-verified in the final code (present AND behaving as locked),
not assumed. Verdicts:

| # | Locked behaviour (source) | Verdict |
|---|---|---|
| 1 | v1.1.7 onConnect: DEFAULT_PLAYER_COMMANDS verbatim + tripwire log | **LOCKED** — git diff vs v1.1.17 shows zero changes inside onConnect; tripwire string in dex |
| 2 | Player = C3c Clean Minimal: Like/EQ/Queue/Info only, full-width Add to Playlist, single quality chip, no Speed/Timer/pro/Lyrics button | **LOCKED** — NowPlayingScreen doc + action row verified; no forbidden controls |
| 3 | Shuffle twist + repeat spin animations (v1.1.14) | **LOCKED** — present in NowPlayingScreen |
| 4 | Tap-to-play (v1.1.17): immediate playQueue, 30-min freshness, background refresh, forced refresh on error, prewarm, LoadControl 15000/50000/500/2000, tap-to-sound line | **LOCKED** — constants verified (STREAM_URL_FRESH_MS = 30 min; BUFFER_* exact); refresh/prewarm/error paths present, now generation-guarded by B |
| 5 | Selection smoothness (v1.1.17): 0.98/120 ms press scale, fixed 20 dp status slot, pendingTrackId, ~192 px list artwork, no indexOf scans | **LOCKED** — TrackRow + decode buckets verified |
| 6 | Search rule (v1.1.9): queue = tapped + trending | **DEVIATED-FIXED** — see Workstream F (the rule existed but consulted a fresh re-fetch that silently degraded to search-context) |
| 7 | Hi-Res FLAC twin marker in Search rows | **LOCKED** — in TrackRow exactly as v1.1.9 shipped it (flag set only by the search layer) |
| 8 | Format badge absent from all list rows; player chip + Audio Info only | **LOCKED** — no kbps badge in any row surface |
| 9 | "Saavn"/"JioSaavn" hidden except Settings → Online Sources; display name "Online" | **LOCKED** — dex scan: JioSaavn only in the two Online Sources strings; sourceDisplayName = "Online" |
| 10 | Navigation (v1.1.10/v1.1.13): one root-owned stack per tab, Back pops one, re-tap = full reset, tab switch preserves chains | **LOCKED** — tabStacks in MainActivity verified |
| 11 | Recents swipe = FULL STOP + swipedAway latch; Home/screen-off background play untouched | **LOCKED** — onTaskRemoved + latch gates in ensureConnected verified |
| 12 | Feeds (v1.1.12): holders above tabs, no refetch/flash on tab return, pull-to-refresh real + 30 s guard, fade-in on data land | **LOCKED** — HomeFeedState/SearchFeedState, stamp guards, 30 s guard, FadeInSection verified; stamp extended with language by D |
| 13 | Cache (v1.1.12): wipe on un-cancellable scope + cache_wipe_pending self-heal + Diagnostics byte line; downloads never touched | **LOCKED** — PlaybackService cleanupScope wipe + pending flag + byte line verified; wipe covers cacheDir only |
| 14 | Library (v1.1.10): ONLY Songs + Offline, both A→Z; local OFF removes the tab | **LOCKED** — two section chips only; tab reflow on sourceLocal verified |
| 15 | Playlists (v1.1.11): pagination to exhaustion (cap 500); ONE shared grid (GridSpec); zero categories hidden; browse labels below art; mood cards pure cover | **LOCKED** — SaavnSource paging loop, exactly one LazyVerticalGrid, AllPlaylistsScreen + mood cards verified |
| 16 | Home (v1.1.8–v1.1.10): Your Playlists (cap 30) + New; Liked Songs; trending carousel cap 50; playlists A→Z at store read; playlist detail + Rename; single-line PlaylistNameField; ONE CreatePlaylistDialog; v1.1.8 Add-to-Playlist popup app-wide | **LOCKED** — caps (take(30)/take(50)), ORDER BY name COLLATE NOCASE at the store read, single dialog definition, shared field — all verified |
| 17 | Theme/UI: So tokens (no hardcoded Color(0x…) under ui/), central insets, Audio Info specimen, Settings toggles live | **LOCKED** — zero hardcoded colours under ui/ outside Theme.kt; sonoraSafeArea central helper; toggles spot-verified live-wired (gapless/crossfade apply live, source toggles drive fetch signatures, DSP bypass honoured in the processor) |
| 18 | Karaoke (v1.1.17): fully absent + first-launch cleanup + reclaim log | **LOCKED** — dex: zero .so / onnx / Karaoke; cleanup + reclaim line present in MainActivity and dex |
| 19 | DSP (v1.1.0/v1.1.5): 10-band EQ + preamp, ReplayGain from tags, per-route presets + AutoEq import, limiter default OFF, balance, bit-perfect badge-only, DSP bypass | **LOCKED** — all verified in DspRuntime/DspLogic/TagReader/EqualizerScreen |
| 20 | Foundations: local scan/library/playback; Archive/Audius/Jamendo-blank-key; Saavn mirror failover (sumit.co → vercel.app → saavn.dev); offline cache/download; lyrics engine with NO UI surface; SAF backup/restore; Diagnostics self-test; queue drag-reorder; content dedupe in feeds | **LOCKED** — each verified in code; Jamendo blank-key short-circuit intact; self-test tone generator intact (and now joined by the hearing-test generator) |
| 21 | Sleep Timer + Speed engines dormant, no UI (v1.1.8) | **LOCKED** — no UI surface anywhere |
| 22 | Bass boost / Virtualizer / Crossfeed active (v1.1.5 EQ3) | **SUPERSEDED-BY-ORDER** (24 Nov 2026) — Bass & Stage removed in this build; see Workstream A |
| 23 | Previous restarts song when >3 s in (Media3 convention, pre-v1.1.18 app behaviour) | **SUPERSEDED-BY-ORDER** (24 Nov 2026) — Workstream E |
| 24 | Name Badge = fixed M2 look (v1.1.9/v1.1.10 defaults) | **LOCKED as defaults** — Workstream C's new options all default to the exact M2 look; the default-config tests stay green |
| 25 | Home feeds are Telugu-only (pre-v1.1.18) | **SUPERSEDED-BY-ORDER** (24 Nov 2026) — Workstream D; Telugu remains the default and its queries are byte-identical |

No other silent deviations were found. Two near-misses worth
recording: the Hi-Res FLAC marker lives in the shared TrackRow
(it reads as "in Search" in the v1.1.9 notes because the flag is
only ever set by the search layer — behaviour identical to the
locked build, verified against the v1.1.9 tree); and the mood
card / browse rules were re-checked against the actual
composables, not the summaries.

---

## Honest limits
- **No device run.** Nothing in this build was executed on a
  phone or emulator (emulator route closed by the user's order).
  The phone checks that matter most: a skip-burst Diagnostics
  paste (the "transport burst" line), the "bass & stage removed"
  migration line on first launch, a Search play line naming its
  branch, the hearing test end-to-end (beeps are generated
  locally, so this works offline), and Previous from the
  notification mid-song.
- **The hearing test measures RELATIVE hearing.** There is no
  absolute SPL calibration (headphone sensitivity is unknown),
  so thresholds are meaningful only against the user's own best
  frequency — which is exactly the compensation model, and the
  screen says "not a medical test".
- **Beeps bypass the DSP chain by design** (see the mechanism
  choice) — including any system/vendor effects on the device.
- The ForwardingPlayer override covers session-routed Previous
  presses; a vendor ROM that implements its own media-button
  handling outside the session is outside the app's reach.
- Workstream G is a code-level audit: every item was verified
  present and wired as locked, but only the user's phone can
  prove runtime behaviour (the standing ship gate for playback
  claims remains his Diagnostics paste).
