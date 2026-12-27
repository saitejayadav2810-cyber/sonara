# Sonora v1.1.27 audit — stable: notch media controls fix

Base: v1.1.26 (`8738bb6`). User video report (3 Dec 2026):
the notch media controls disappear when Next is tapped; make
it stable.

## Evidence from the video

- The notch media card shows while the first song plays.
- The shade carries the Sonora notification ("Playback
  ready") under Silent.
- After tapping Next, the song changes and keeps playing,
  but the notch media card is gone.

## Root cause

Media3's MediaSessionService default idle-notification mode
(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_AFTER_STOP_OR_ERROR, mode
3 in MediaNotificationManager) ties notification visibility
to idle-state bookkeeping. A track switch passes through a
brief IDLE/loading gap (single-item setMediaItem, stream
load), and the media controls drop during that gap instead
of riding through the transition.

## Fix

- `setShowNotificationForIdlePlayer(
  SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)` in
  PlaybackService.onCreate: the media notification and its
  controls stay up across track-switch gaps, pauses and
  loading, for as long as the session exists.

## Stability sweep (related surfaces re-checked)

- Earbud routing (v1.1.24): next/previous intercept intact;
  play/pause keep Media3 default handling.
- Pinned notification buttons (v1.1.26 restore): intact.
- ENDED recovery (v1.1.26): intact.
- Play recovery after stop/ended (v1.1.25): intact.
- Wake mode, notification permission request,
  transport-only external controllers: intact.
- Locked player design, search queue rule, Previous-always,
  recents-swipe full stop, v1.1.7 onConnect rule: intact
  (no changes in this build beyond the idle-notification
  mode).

## Gates

- Tests: 216/216 green.
- APK: `Sonora-v1.1.27.apk`, **14,141,270 bytes**, SHA-256 `c34a2ea9c0e73308f89f4be5b50b4e59c96b17e5130c7d097af1d1e428981b3b`.
- Dex proof: `playerCommands=` tripwire present.
- Not device-tested. Phone check: tap Next — notch media
  controls stay; shade card keeps song title and buttons.
