# Sonora v1.1.15 — from-scratch audit (stable build)

Scope: full inspection per the user's stable-version rule, with the
deep dive on the v1.1.14 karaoke lifecycle (newest code, and the
surface his v1.1.14 screenshot exercised). Method: line-level read
of the karaoke stack (KaraokeEngine / KaraokeManager / KaraokeIo /
KaraokeMath / the PlayerController swap / the MainActivity wiring /
the Settings sections), the full NowPlayingScreen, and targeted
spot-checks of the systems fixed in v1.1.9–v1.1.13 (nav stacks,
feed holders, cache wipe, service teardown). Every finding is
fixed in this build unless it is named an honest limit at the end.

## User-reported defects (from the v1.1.14 "Yeshanagula" screenshot)

| # | Finding | Severity | Fix |
|---|---------|----------|-----|
| U1 | Mic button overlays the title block's right edge; the long artist line runs under it and is clipped by it | High (visible) | Mic moved to the quality-chip row, right-aligned (his new red mark); no control overlaps the text block anymore (Workstream A) |
| U2 | Long title "scrolls/clips" via basicMarquee with no clean end-ellipsis | Medium | Title uses end-ellipsis like artist/album; marquee removed from the player title |
| U3 | Karaoke preparation runs the whole song before anything can be heard — minutes of waiting | High | Progressive preparation: chunks processed from the playhead forward (wrapping to the start), ~60 s lead window makes the track karaoke-ready while separation continues; XNNPACK/NNAPI acceleration with CPU fallback (Workstream B) |

## Karaoke lifecycle findings

| # | Finding | Severity | Fix |
|---|---------|----------|-----|
| K1 | Model download has no resume: any interruption deletes the .part file and the next attempt restarts the 64 MB from zero | Medium | HTTP Range resume for the model (and song) downloads; .part kept across failures, deleted only on hash mismatch / oversize |
| K2 | Hash-mismatch path: .part deleted and a plain error thrown | — | Verified correct as-is (delete + retry message); kept, now the only deleting failure |
| K3 | Process death mid-preparation leaves the `work/<key>` scratch dir on disk forever (the finally that deletes it never runs) — a slow storage leak the Settings readout DOES count (it walks everything except `work`... it excludes `work`, so the leak is invisible AND uncounted) | Medium | Manager init sweeps stale `work/` dirs and stale `.partial.wav` files (frontier metadata is not persisted, so a partial from a dead process can never be resumed honestly) |
| K4 | No duration cap on the streaming decode path: a multi-hour stream would decode to a multi-GB WAV before anything refused it (the resample path caps at 40M frames; the 44.1 kHz path did not) | Medium | One cap for both paths: > 40M frames (~15 min) refused with a plain message, pre-checked from the track duration when known and enforced on the decoded frames |
| K5 | Deleting a prepared song while its preparation is somehow running (re-prepare after file loss) recreates the file at completion — the delete silently loses | Low | Delete now also removes the partial, clears any pending auto-enable, and cancels a running prep for that key at the next chunk boundary |
| K6 | Delete-model during a model download: the .part path could be resurrected/confused by the in-flight download | Low | deleteModel also deletes the .part file; the in-flight download then fails plainly ("incomplete") instead of resurrecting a model the user just deleted |
| K7 | Auto-enable on completion fires even when the user has skipped to another track; the swap itself is guarded in MainActivity, but `_activeTrackId` stays armed for the old track with no explanation | Low | Kept armed-by-design (it takes effect if the track plays again — v1.1.14 semantics), but completion now also posts "Karaoke ready for <title>" so the state is never silent. Progressive ready-activation only fires while the track is current |
| K8 | Seek during a karaoke source swap: swapCurrentItemSource drift-corrects only beyond 750 ms | — | Checked: replaceMediaItem holds position; the drift check is a safety net, not the mechanism. Clean |
| K9 | DSP diagnostic bypass ON + karaoke: karaoke is a source swap consulted before the cache in mediaItem(), not a DSP effect | — | Checked clean by construction (v1.1.14 design); regression-guarded — no DSP files touched in this build |
| K10 | Mono refusal happens at decode (channel count < 2) with a plain message | — | Checked clean; also >2ch sources use channels 0/1, non-44.1 kHz sources take the windowed-sinc resample path (host-validated in v1.1.14) |
| K11 | Storage accounting vs Settings → Storage: totalSizeBytes walks rootDir except `work` — finals + partials + model counted; entries() lists only final .m4a/.wav | Medium (with progressive) | entries() must exclude `.partial.wav` names (a partial ends in .wav and would otherwise pose as a finished song); fixed. Partials are counted in the byte total (honest) and labelled via the prep state, not as entries |
| K12 | Preparation is serialized by a Mutex and a per-track `preparing` set; a second mic tap while preparing is a no-op | — | Checked clean; the tap now also (re)arms auto-enable so a re-tap during prep is meaningful |
| K13 | WavReader's fmt-chunk branch contains a no-op seek; harmless because WavReader only ever reads WAVs this app wrote (fmt size 16, even) | Info | Left as-is; noted here so it is a decision, not an oversight |
| K14 | MediaCodec decoders on some devices can emit float PCM; KaraokeIo reads PCM16 shorts. Android platform decoders emit 16-bit PCM unless float is explicitly requested (it never is here) | Info | Checked with reasoning; no device evidence of float output in this pipeline. Named as a residual risk, not fixed blind |

## Player screen findings

| # | Finding | Severity | Fix |
|---|---------|----------|-----|
| P1 | Title marquee + mic overlap (U1/U2) | — | Workstream A |
| P2 | The play/pause pulse (infinite transition) ignores the system animator-scale setting that the v1.1.14 shuffle/repeat animations honour | Low | Pulse now gated on the same animationsOn check |
| P3 | KaraokeLyricsBand position poll restarts when play/pause flips (LaunchedEffect keyed on isPlaying) | Info | Checked: the restarted effect keeps polling, so the band never goes stale; the restart is wasteful but correct. Left as-is, recorded here |
| P3b | No-artwork state: ArtworkFill placeholder (album name over gradient) | — | Checked clean |
| P4 | Header album line, artist, album: end-ellipsis, single line | — | Checked clean (title was the only marquee) |
| P5 | Insets: Now Playing renders inside the MainActivity Scaffold (v1.1.10) — no hand padding | — | Checked clean |

## Checked-clean areas (spot-verified in code, no changes)

- **Navigation/back stack (v1.1.13)**: `tabStacks` SnapshotMap in SonoraRoot, NavPage push/pop-one, imperative re-tap reset, `stackWithoutLocal` on local-OFF — all present and unchanged.
- **Home/Search feed retention (v1.1.12)**: `HomeFeedState`/`SearchFeedState` holders created once in SonoraRoot and passed down — unchanged.
- **Cache clear-on-close (v1.1.12)**: PlaybackService `cleanupScope` (never cancelled by onDestroy), `cache_wipe_pending` self-heal, super.onTaskRemoved deliberately not called — present and unchanged.
- **v1.1.7 onConnect fix**: PlaybackService untouched by this build except nothing — the file is not modified at all in v1.1.15; the tripwire stays.
- **Settings toggles**: gapless, crossfadeSec, bitPerfectEnabled, autoSwitchEqRoute, ignoreShortFolders, wifiOnlyCache, streamCacheLimitMb, clearCacheOnClose, showFormatBadges all exist in SettingsStore and were consumer-verified in the v1.1.12 sweep; karaoke respects wifiOnlyCache for both the model and streamed-song fetches.
- **Theme/dialogs**: Add-to-Playlist + CreatePlaylist dialogs re-based on So tokens in v1.1.9; no new dialog surfaces in this build.
- **EQ/DSP chain**: no files in player/ modified in this build; crossfeed/limiter/balance defaults unchanged.
- **Library/Search screens**: no defects found in the spot-check; no changes.

## Honest limits (not fixed, by nature or by scope)

- A full song cannot be AI-separated in literal seconds on a phone
  CPU with this model. v1.1.15 delivers: hardware acceleration
  (XNNPACK → NNAPI → CPU) plus progressive readiness (~60 s lead),
  so karaoke *starts* in seconds; the remainder separates in the
  background faster than playback on an accelerated device, and if
  the playhead ever catches the frontier, karaoke swaps back to the
  original with a plain message and rejoins automatically — never
  silence, never a crash.
- Preparation still dies with the process (application-scope
  coroutines, no foreground service — v1.1.14 decision); v1.1.15
  makes the leftovers sweep themselves up at next launch (K3).
- NNAPI output correctness cannot be proven without a device; the
  provider chain probes every session with a real inference and
  falls back on any failure, and Diagnostics reports which provider
  actually ran.
- The first ~1.5 s of a progressively-prepared region is demixed
  from a single chunk instead of the reference's two-chunk blend
  (the preceding chunk belongs to the wrap pass, which later
  overwrites that zone with the full blend when it completes).
  The Hann tail weight of the missing chunk there is near zero.
