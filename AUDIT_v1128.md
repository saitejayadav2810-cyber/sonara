# Sonora v1.1.28 audit — plain notification removed

Base: v1.1.27 (`9c2d303`). User screenshot report
(3 Dec 2026): without the notch media card, the shade shows
a plain "Sonora Audio / Playback ready" notification, and
tapping it does not open the app. He asked for the useless
notification option to be removed.

## Root cause

The plain notification was Sonora's own manual foreground
placeholder (`promoteToForeground`, added in v1.1.5 for the
explicit `startForegroundService` insurance start). It had
no content intent, so taps did nothing, and it could sit in
the shade instead of the real media controls. The v1.1.27
idle-notification override also kept a notification up for
an idle player.

## Fix

- Removed the explicit foreground-service start from
  PlayerController; the controller bind starts the service
  and Media3 posts the real media notification when
  playback begins.
- Removed `promoteToForeground` and the manual
  "Playback ready" notification entirely.
- Removed the v1.1.27 idle-notification override; Media3
  default notification behaviour is back.
- Session activity intent now uses CLEAR_TOP + SINGLE_TOP,
  so tapping the media notification brings the app forward.

## Gates

- Tests: 216/216 green.
- APK: `Sonora-v1.1.28.apk`, **14,141,270 bytes**, SHA-256 `178750539b050569025f58c2e61c5981118f9689e56f45bf185dfacff3478a18`.
- Dex proofs: `playerCommands=` tripwire present; "Playback ready" placeholder text absent.
- Not device-tested. Phone check: no plain "Playback
  ready" notification; media card tap opens the app.
