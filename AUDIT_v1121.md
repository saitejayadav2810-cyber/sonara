# Sonora v1.1.21 audit — player transition and settings customization

Date: 27 Nov 2026
Base: v1.1.20 (`c5f0d34`)
Version: 1.1.21, versionCode 23

## User report

The screen recording showed the Now Playing screen leaving with a
double-exposure effect: player artwork and text faded through the
Home or Settings page underneath, so both pages were visible at
once during the back/collapse transition.

## Root cause

The root `AnimatedContent` cross-faded the entering and leaving
screens while also sliding the entering screen. During that overlap
both screens were semi-transparent, which made text and artwork
from the player show through the page below.

## Fixes

1. Player transition: opening the player now slides the opaque
   player up over the main screen; closing it slides the opaque
   player down and reveals the main screen underneath. No player
   fade is used, so player text cannot ghost through Home or
   Settings.
2. Tab, detail, and Settings section transitions now slide opaque
   panels instead of cross-fading transparent content.
3. Motion style setting: Smooth, Reduced, or Off. The system
   animator scale still wins when system animations are off.
4. List density setting: Comfortable or Compact track rows.
5. Mini-player progress setting: show or hide the thin progress
   bar under the mini player.
6. Keep screen on while playing setting in Playback & Audio.

## Checked clean

- The locked player design remains unchanged.
- PlaybackService session command handling was not changed.
- The v1.1.20 queue duplicate-key fix remains in place.
- New settings persist through SettingsStore and apply through
  the existing root version bump.

## Gates

- Unit tests: **205/205 green**.
- Manual build: `VERSION_CODE=23 VERSION_NAME=1.1.21 ~/workspace/manual-build/build-sonora.sh` — BUILD OK.
- APK: `Sonora-v1.1.21.apk`, **13,989,718 bytes**, SHA-256 `8e907d3c88a279f027922e9aeadef34b537023caacb095667c880fd2f2446fa5`.
- `aapt2 dump badging`: `com.sonora.audio`, versionCode 23, versionName 1.1.21, minSdk 26, targetSdk 34.
- `apksigner verify`: same debug signer, SHA-256 `29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`.
- `zipalign -c -p 4`: OK.
- Dex closure gate passed: 21,784 dex classes, 13,560 visited from 66 seeds, no missing classes.
- Dex proof: `motion_mode`, `compact_lists`, `mini_player_progress`, `keep_screen_on_playing`, `queue_missing_`, and `playerCommands=` strings present; no `.so` entries in the APK.
- Drive: Sonora Project folder file `11Up1tGo24iywRacveAVFkvWKgxgroAWa`; Drive size matches local size; anyone-with-link reader permission verified.

## Phone checks

1. Open a song, press Back or the down arrow, and confirm the
   player slides down cleanly with no double text.
2. From the player, tap Home and Settings and confirm the page
   change is clean.
3. Try Settings → Appearance → Motion style Reduced and Off.
4. Try Compact list density and the mini-player progress toggle.
5. If Keep screen on while playing is enabled, confirm the screen
   stays awake during playback and can sleep after pause.
