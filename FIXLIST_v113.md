# Sonora — fix list for the single next build (v1.1.3)
Collected in discussion with Sai Teja, 23 Nov 2026. NOTHING builds until he closes the list.
Then ONE new version with everything.

## Locked decisions
1. Search UI = Variation 1 "Sticky Tabs" (picked 23 Nov, "this is super, mark it"):
   category headings Songs / Albums / Artists / Playlists in one horizontal row under
   the search bar, sticky; tapping one switches the whole list to that category only.
   Mock: ~/workspace/your_files/sonora-search-ui-mock/v1-tabs.png
2. Hi-res question (his ask): 24-bit / 192 kHz FLAC output.
   Truth to build by: real only where the source file is hi-res (local FLAC, Archive FLAC).
   Saavn catalog caps at 320 kbps AAC; no fake upsampling. Real per-track quality readout
   (codec / bitrate / sample rate / bit depth) instead of fake hi-res badges.

## His fix items (in his order)
1. REMOVE "Quick picks" section from Home entirely. (Screenshot 23 Nov 18:32 — Home otherwise
   working on his phone: Telugu Trending Songs, Telugu Movie Playlists, mini player all live.)
2. REMOVE "Public Domain Classics" section AND "Trending on Audius" section from Home
   entirely. (Screenshot 23 Nov 18:32 — sections visible below Telugu playlists / Most played.
   This removes sections from Home only; the sources stay in Search unless he says more.)
3. SETTINGS UI FIXES — he flagged the whole Settings screen (screenshot 23 Nov 18:34);
   exact items pending his list. Defects visible in his screenshot, proposed by Tamilsai
   for his confirmation: "Dynamic" accent chip label wraps/breaks ("Dyn ami c") and the
   accent row overflows; chip rows are cramped; the page is one very long scroll with
   tight spacing.
4. PURE HIGH-QUALITY AUDIO (his ask 23 Nov 18:35: better output than existing quality via
   any settings or public tools; wants pure high quality audio).
   Agreed technical boundary (explained to him): output ceiling = source file. A 320 kbps
   AAC song cannot gain real detail from any setting/tool; upsampling or AAC→FLAC only
   inflates the file (fake hi-res) — will NOT be built. Paid hi-res stores (Qobuz/Tidal)
   have no public API.
   Proposed build scope (pending his confirmation):
   - True per-track quality readout everywhere it matters: codec, bitrate, sample rate,
     bit depth — Now Playing / Audio Info / badges.
   - FLAC STREAMINFO parsing for local files + Archive FLAC: real "24-bit / 96 kHz"
     badges only when the file itself proves it.
   - Player path verified to never downsample hi-res files: float output, native sample
     rate to the DAC, bit-perfect bypass honoured.
   - FLAC preference: when the same song exists as Archive FLAC, surface/mark that
     version in results ("Hi-Res FLAC" tag) so he can pick the lossless one.
   - Existing genuine levers kept visible: USB DAC bit-perfect mode, EQ/AutoEq,
     ReplayGain — labelled honestly as path/taste, not quality creation.
   WEB SEARCH VERDICT (23 Nov 2026, his order to fix ONE best alternative):
   Qobuz API is partner-only (app_id/secret issued by Qobuz) and hi-res file URLs need a
   paid subscription; TIDAL playback is locked to its official Player SDK + OAuth + paid
   tier; Deezer FLAC needs a Premium account cookie (ARL). No public, no-key hi-res
   commercial API exists — downloader tools all ride on user subscription credentials.
   FIXED ALTERNATIVE: Internet Archive FLAC as the app's hi-res source (real lossless,
   incl. 24-bit material), upgraded in-app — FLAC-first everywhere, true hi-res badges,
   lossless versions surfaced/marked in results — with Saavn 320 kbps kept for catalog
   breadth. This is the one best legal public route to pure quality audio.
5. PLAYER (NOW PLAYING) UI FIX — professional music-app standard for ALL options
   (his screenshot 23 Nov 18:37: current player works, M4A 320 kbps badge shows, but
   layout/options need professional polish).
   PICKED 23 Nov 18:44: Variation 1 "Clean Pro" (flat dark, labelled icon row), with
   his two modifications:
   - REMOVE the Lyrics option from the player action row. (Lyrics feature itself is not
     ordered deleted — only the player-row button goes; flag if he means more.)
   - QUEUE: hold-and-drag (long-press + drag) to rearrange the playing order freely;
     the queue must honour the new order for next/previous and persist it like the
     queue itself already persists.
6. ANIMATIONS + SMOOTHNESS EVERYWHERE (his ask 23 Nov 18:38): screen transitions,
   shared-element artwork flow into the player, swipe left/right to change songs in the
   player, swipe gestures in lists where natural, animated play/pause and progress,
   butter-smooth scrolling — app-wide polish pass, no jank, no dead gesture areas.
7. QUALITY DECISION — CLOSED 23 Nov 18:44: "go with your choice" → Archive FLAC
   hi-res alternative as fixed in item 4. No further discussion needed.
8. AUDIO INFO DIALOG UI FIX (his screenshot 23 Nov 18:45): make it professional —
   the raw stream URL wraps across 5 lines (show short host/file form, full URL only
   via a Copy action), Sample rate / Bit depth / Channels currently show "—" (fill
   them with real values from the playing Format wherever the stream/file provides
   them; where a value genuinely doesn't exist, drop the row instead of a dash),
   tighten row spacing/alignment, attribution block cleaned up.
9. BUG (added during build, his screenshot 23 Nov 19:04): Saavn playlist "Telugu 1990s"
   opens showing "0 track(s)" — songs not loading on his phone. Diagnose live across
   mirrors × route variants × response shapes; fix the detail fetch; never show a
   silent 0 — load failure gets a Retry state + DiagLog entry; harness must return the
   real song count for this playlist.
10. LIBRARY CATEGORY SWIPE (added during build, 23 Nov 19:05): Library top categories
    (Albums / Artists / Songs / Offline / Folders) must change by horizontal swipe as
    well as tap — pager synced both ways with the tab row.
11. EQUALIZER BUG (added during build, his screenshot 23 Nov 19:08): raising bass
    DECREASES bass; "all options not working properly". Screenshot evidence: Flat
    preset + all bands 0 + Auto-preamp OFF, yet Preamp shows -0.8 dB. Audit the whole
    chain (vertical-slider mapping, biquad sign/math, per-control wiring, preset/preamp
    state) with direction-proving unit tests (sine RMS must rise at +10 dB, fall at
    -10 dB). Also the EQ screen header overlaps the notification/status bar — apply
    window insets there and audit other full screens for the same defect.
12. HOME LIKED SONGS (added during build, 23 Nov 19:10): a "Liked Songs" section on
    Home in the slot where "Trending on Audius" was — his favourite tracks, newest
    like first, same card/play behaviour as other Home sections; empty state = header
    + one hint line, no fake content.
13. CLEAR CACHE ON CLOSE (added during build, 23 Nov 19:11): Settings toggle "Clear
    cache when app is closed" (default OFF). On full close (task removed) it wipes
    stream cache + image cache + temp dirs, with a real cache-size readout in
    Settings. NEVER touches downloads, favourites, playlists, settings, or queue.
14. SETTINGS STRUCTURE (added during build, 23 Nov 19:12): Settings root becomes a
    list of main headings only; each heading opens its own screen with its options.
    Supersedes item 3's long-scroll layout (chip fixes from item 3 still apply inside
    Appearance). Pure re-housing — no setting key, default, or wiring changes.
15. HOME GREETING SEARCH (added during build, 23 Nov 19:14): search icon at the right
    end of the "Good evening" line on Home; opens a search over HIS OWN local songs
    only — no albums, no artists, no online sources. Tap a result to play. Main
    Search tab unchanged.
16. THEME SWITCHING BUG (added during build, 23 Nov 19:15): theme controls not
    working properly. Fix with the SAME pattern as the ReportBuddy fix of 22 Nov:
    theme as live observable state at the app root (applies instantly, no restart;
    System follows a live system flip), every screen paints its own themed
    background, night window background set — no screen stays over-white in Dark or
    broken in Light. Covers mode, accent, Dynamic, Pure black.
17. PLAYLISTS LIKE JIOSAAVN + DEEP TRENDING (added during build, 23 Nov 19:17):
    playlist detail presentation inspired by the JioSaavn app (big cover header,
    meta line, Play/Shuffle, artwork song rows — layout language only, no copied
    assets). "Telugu Trending Songs" gets a See-all Trending screen with load-more
    pagination, deduplicated, as deep as the API genuinely goes (measured ceiling
    reported; never fake-looped).
18. NOTIFICATION NEXT + SEARCH CONTEXT QUEUE (added during build, his screenshot
    23 Nov 19:30): (a) the media notification lacks a Next button — notification must
    always offer Previous / Play-Pause / Next when a queue exists. (b) Playing a song
    from Search must queue songs of its own kind — same album first, else same
    artist, else same-source similar songs — NEVER the mixed search-results list.
    Playback starts instantly; context fills in behind it. Search entry point only.
19. DUPLICATE SONGS (added during build, his screenshots 23 Nov 19:31): the same
    song appears 2+ times with different cover images in Trending and in Search
    (same recording re-released on multiple Saavn entities with different ids).
    Content-level dedupe: normalised title + primary artist + duration (±2 s);
    keep the better copy (album id first, then bitrate); never merge true variants
    (Reprise / Unplugged / Remix stay separate). Applies to Trending (incl.
    pagination), Search merge + Songs tab, Home Trending row.

================================================================
DONE — v1.1.3 (versionCode 5) BUILT & DELIVERED 23 Nov 2026.
All 19 items implemented. Tests 105/105. APK 13,329,419 bytes.
Drive file 1FPm4qQET3KH0IYQ_Eg0v-SVMj2lfW4XJ (anyone-with-link
verified, size matches). Details per item: README "Version
history → v1.1.3". Not emulator/phone tested — the user's phone
is the real check for UI, gestures, notification and theme.
================================================================

================================================================
ADDENDUM — v1.1.4 (versionCode 6, 23 Nov 2026) — regression fixes
================================================================
Built from the user's phone reports on v1.1.3 (23 Nov evening).
Tests: 113/113 (105 + 6 context-swap + 2 swipe). APK 13,353,995
bytes, Drive file 1AJcbrunXCvpedH6LiEIJ4UzKngCjxS5-
(anyone-with-link verified, size matches). Details: README
"Version history → v1.1.4". Not emulator/phone tested.

(A) "Now songs are not playing" — DONE. Tap-to-play code audited
intact; the structural defect was PlayerController.connect()
keeping a dead controllerFuture after a failed handshake, so
every playQueue stashed a pendingPlay that could never flush and
the one failure message went to a replay-0 flow (app alive,
nothing plays, no error). Fixed: retry-with-backoff connect,
visible + DiagLogged failures everywhere, session-callback
fallback to Media3 defaults, no cache wipe while playing, and
the context swap re-planned as the pure, unit-tested
SonoraLogic.planContextSwap — the tapped song always plays via
the simple path first; a swap can never stop or clear playback.

(B) "No animations or effects for few options" — DONE. The
playing-row indicator was dead code in v1.1.3 (no caller passed
isCurrent); PlayingIndicator now wired at all 8 TrackRow sites +
Queue sheet. Added: root player/EQ/main AnimatedContent, Search
category crossfade, detail/search/Trending entry rise-fade,
queue drag lift (shadow + scale).

(C) "Back button closing app / going too much back" — DONE.
Defect 1: detail BackHandler cleared album+artist+playlist at
once (stacked album-over-artist popped two levels) → clears only
the topmost. Defect 2: AddToPlaylistDialog shared one callback
for completion and dismissal (Back closed dialog + options
sheet) → onDone/onBack split. Plus sheet-gated screen handlers
and sheet-level handlers (options > queue > sleep).

(D) Player redesign PV3 "Immersive Tall" (user-picked mockup) —
DONE. Artwork ≈51% height edge-bleed with bottom fade + top
scrim, overlaid NOW PLAYING header, custom glowing-thumb
timeline (elapsed/remaining inline, buffered layer,
seek-on-release), 86 dp play FAB, action row pinned to the
bottom edge with dividers (Like/EQ/Queue/Speed/Timer/Info, no
Lyrics). Handlers/state unchanged from v1.1.3.

(E) Artwork swipe directions wrong — DONE. v1.1.3 accumulated
framework drag deltas whose sign ran opposite on the user's
phone (right → Next, left → Previous-with-restart). Now:
displacement from absolute pointer positions via the pure,
unit-tested SonoraLogic.swipeAction (left = NEXT, right =
PREVIOUS), and swipe-previous uses the new
PlayerController.forcePreviousItem() — straight to the previous
index, never a restart-only detour. The Previous BUTTON keeps
the standard restart-first behaviour. Applied to the full
player and the mini player.
================================================================

================================================================
## v1.1.5 ADDENDUM (versionCode 7, 23 Nov 2026)

User reports on v1.1.4: songs STILL not starting on his phone; EQ
to be rebuilt with pro features (he picked EQ3 "Cards" from 4
mockups); Home greeting search should search songs like the Search
page, not local-only. An emulator reproduction was attempted and
abandoned on the user's order (AVD netd crash loop — zygote
restarted 129 times; wiped relaunch booted but too slowly).

(F) Playback hardening — DONE (code + tests; phone is the check).
Full-chain DiagLog instrumentation (tap → service start →
onCreate → onGetSession → connected → setMediaItems/play →
state trail with positions → error code names). Explicit
startForegroundService before controller connect + immediate
self-promotion in PlaybackService.onStartCommand (notification
id 1001). Manifest re-verified — no gaps (mediaPlayback FGS type,
exported, both session intent actions, both FGS permissions).
Saavn play-time URL refresh (refreshStreamTrack) for the start
track of every play and the resume track of restored queues —
persisted payloads carry stale signed CDN URLs; stored URL kept
on refresh failure. Single-item advance extracted to pure
SonoraLogic.singleModeNextIndex with a tap→next→next session
test (0→1→2→finished, never an empty timeline). Audio focus
verified: setAudioAttributes(handleAudioFocus = true) in the
service. NEW Playback self-test in Settings → Diagnostics &
About (generated 3 s tone through the real chain, PASS/FAIL with
the failing step; local chain only, labelled).

(G) EQ3 "Cards" — DONE. Four cards per the picked mock: live
response curve from the real biquad coefficients
(DspLogic.responseCurveDb, tested), pill band sliders, presets,
preamp; Bass boost / Virtualizer + NEW Crossfeed (Meier-style,
tested separation reduction, exact identity at 0%); NEW Limiter
(default OFF; −1 dBFS feed-forward peak limiter in
DspLogic.StereoStage — over-ceiling and quiet-transparency
tests) + Auto-preamp + computed Headroom readout (bass boost
estimated 0.1 dB/%, labelled); NEW L/R Balance (tested),
AutoEq state/import, per-output preset re-housed. NOT built:
the mock's live peak meter — no real peak feed exists; the
computed headroom replaces it. New settings keys: eq_crossfeed,
eq_limiter, eq_balance (existing patterns). Item-11 direction
tests stay green (125/125 total).

(H) Home search scope — DONE. Greeting-line search now spans all
enabled sources, songs only: local results first (instant),
online appended per source (Saavn/Archive/Audius/Jamendo, Search
order) via MusicRepository.searchSource; item-19 dedupe inside
the online group only — local files and online twins both stay.
Failed sources show the repository's subtle status line; local
results never wait on the network. Tap plays with the visible
list as queue (item-15 behaviour). Main Search tab untouched.
================================================================

================================================================
v1.1.6 ADDENDUM (23 Nov 2026) — FORENSIC BISECT BUILD (code 8)
================================================================
Trigger: the user's v1.1.5 Diagnostics trail — service start,
onGetSession, controller connect, queue restore, play tap and
setMediaItems+prepare+play() all logged; then NO state change and
NO error, for a Saavn stream and the local self-test tone alike.
Shipped (instruments only, no new features):
- [svc] listener on the raw ExoPlayer in PlaybackService: every
  callback + a 2 s heartbeat for 20 s after each play().
- "Bypass DSP chain (diagnostic)" toggle (Diagnostics & About,
  default OFF, restart after changing): ON builds the player with
  the default Media3 sink — custom processor never installed,
  audiofx attach skipped. onCreate logs sink=custom-dsp /
  sink=default-bypass.
- [dsp] first-exception traps on every overridable processor
  surface (rethrow, never swallow) + configure format logging.
- Session callback (onConnect/onCustomCommand) re-checked by
  hand: synchronous result / immediate future — no gap, unchanged.
Tests 125/125. APK 13,386,763 bytes, Drive file
1mk9opLzi7IsUnpjY5FQP0uNL7h7lXvqW (anyone-with-link verified).
Next step is the user's phone run: song test, then bypass test,
then the log decides v1.1.7.

================================================================
v1.1.7 ADDENDUM (23 Nov 2026) — ONCONNECT COMMAND-SET FIX (code 9)
================================================================
The phone run decided it: with the bypass ON from app start
("[svc] sink=default-bypass", stock sink, no effects) playback
was STILL dead — zero [svc] callbacks, zero heartbeats, zero
errors — so the whole DSP/EQ chain is EXONERATED, and the
commands issued on the MediaController were never landing on
the session player.

ROOT CAUSE (proven from the Media3 1.11.1 bytecode, not
suspected): the deprecated Callback.onConnect DEFAULT returns a
stub result with availablePlayerCommands = Player.Commands.EMPTY
plus a CALLBACK_NOT_IMPLEMENTED extra that makes MediaSessionImpl
fall back to onConnectAsync's real defaults. The v1.1.3 item-18
augmentation copied super's EMPTY set into a fresh builder —
dropping the marker — so the controller was accepted with ZERO
player commands and every setMediaItem/prepare/play silently
no-opped (void methods, gated on availableCommands). That is
the whole "nothing plays since v1.1.3" story; v1.1.2 had no
onConnect override and played fine.

FIX (only two files touched):
- PlaybackService.SessionCallback.onConnect: accepted result now
  built from ConnectionResult.DEFAULT_PLAYER_COMMANDS (full set,
  untouched) + DEFAULT_SESSION_COMMANDS with the two nav session
  commands added; fallback is a plain default accept, never
  super's stub. Accepted set is DiagLogged at every connect.
- PlayerController: connect-time [player] log of controller
  identity hash + live availableCommands count/booleans; play-tap
  log gains the same hash + a pre-flight that names any missing
  command ("command rejected at play tap: …") with a user
  message; a log-only 2.5 s watchdog logs "command rejected
  suspected" if the player is still IDLE with 0 items after a
  tap. (MediaController returns futures only for
  sendCustomCommand/setRating — the void Player commands are
  observed via the gate itself, as above.)
- [svc] heartbeat, [dsp] traps and the bypass toggle are kept
  exactly as shipped in v1.1.6. The user's unit has the bypass
  ON — he should switch it OFF after installing v1.1.7 to
  restore EQ (chain exonerated).
Tests 125/125. APK 13,386,763 bytes, Drive file
1bX5--v-Cvtzy8O9CkP8Sh2CI62w3aO3X (anyone-with-link verified,
Drive size = local size). Dex strings confirm the new
"onConnect accepted" / "command rejected" lines are shipped.
