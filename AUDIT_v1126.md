# Sonora v1.1.26 audit — regression fix + requirements deviation check

Base: v1.1.25 (`c8f5da9`). User report (3 Dec 2026): a searched
song does not continue to the next song; the background media
controls (notch/shade) no longer appear; check for deviations
from the original requirements.

## Deviation found and reverted

- **Notification pinned buttons (v1.1.3 item 18A requirement).**
  v1.1.25 removed the single-item pinned Previous/Next
  session-command buttons, expecting standard buttons to cover
  both modes. After that update the background media controls
  stopped appearing on the user's phone. The pinned layout is
  restored exactly as before (single-item mode pins the
  buttons; gapless mode uses the standard set), including the
  v1.1.9 service-restart re-apply.

## Search-play next-song hardening

- The search queue rule itself is unchanged (tapped song +
  trending feed, search-context fallback). The failure mode
  "song ends, nothing next" happens when the player timeline
  and the app queue desync — the player reports ENDED while
  the queue still has a next song. v1.1.26 adds an ENDED
  recovery: continue into the next queue song (seek when the
  timeline has it, rebuild the timeline from the queue when
  it does not). Pure decision `SonoraLogic.endedRecoveryIndex`
  (repeat-one excluded), unit-tested, logged to Diagnostics
  as "ended with next available".

## Requirements deviation check (original standing rules)

- Search tap queue = tapped song + trending feed: **intact**
  (MainActivity onSearchPlay unchanged since v1.1.18).
- Previous always goes to the previous song: **intact**
  (session ForwardingPlayer + bridge previous).
- Locked C3c player design + Download icon at mic spot:
  **intact** (NowPlayingScreen untouched since v1.1.23).
- "Saavn" name hidden except Settings → Online Sources:
  **intact** (only SettingsScreen carries the name).
- Recents swipe = full stop: **intact** (onTaskRemoved
  unchanged).
- v1.1.7 onConnect rule: **intact** for Sonora's own
  controller (DEFAULT_PLAYER_COMMANDS untouched,
  `playerCommands=` tripwire present).
- Home rails / Library Songs+Offline / customisation:
  **intact** (HomeScreen/SearchScreen untouched since
  v1.1.23).
- Earbud next/previous (v1.1.24): **kept**.
- v1.1.25 gap fixes (wake mode, notification permission,
  play recovery, transport-only external controllers):
  **kept**; only the custom-layout removal is reverted.

## New logo

User picked the headphones logo (gold headphones + white wave
on dark) from four options; launcher icons regenerated at all
densities (legacy, round, adaptive foreground).

## Gates

- Tests: 216/216 green (215 + endedRecoveryIndex).
- APK: `Sonora-v1.1.26.apk`, **14,141,270 bytes**, SHA-256 `3cdb285c415045bd1b477b6b51f3bea6d8a7ac3e4e32b8a6efaab8f661eb1c56`.
- Dex proofs: `playerCommands=` tripwire present; ENDED
  recovery log present.
- Not device-tested. Phone checks: background media controls
  appear again; searched song continues into the next song.
  If either still fails, the Diagnostics log now names the
  exact step ("ended with next available", "context swap
  refused", "search play: queue = tapped + N trending").
