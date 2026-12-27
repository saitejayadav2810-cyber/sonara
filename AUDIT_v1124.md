# Sonora v1.1.24 audit — earbud next/previous fix

Base: v1.1.23 (`4653d24`). User report (3 Dec 2026): earbud taps
to change songs do not work.

## Root cause

Earbud and Bluetooth next/previous commands reach the media
session player directly. They never use the notification's
custom Previous/Next buttons (those route through
NotificationNavBridge to PlayerController). Media3's default
media-button handling calls the session player only — and in
single-item mode (gapless off or crossfade on) the timeline
holds one item, so the player advertises no seek-to-next or
seek-to-previous command and the taps are dropped. The
notification buttons kept working because they take the custom
route; the earbuds did not.

## Fix

- `SessionCallback.onMediaButtonEvent` now routes
  KEYCODE_MEDIA_NEXT / KEYCODE_MEDIA_PREVIOUS presses through
  NotificationNavBridge to PlayerController.next()/previous() —
  the same logic as the on-screen buttons (queue steps, wrap
  rules, single-item advance). Play/pause and all other keys
  keep Media3's default handling. Every media button event is
  logged to Diagnostics (`media button: keyCode=… action=…`).
- The session ForwardingPlayer always advertises the four nav
  seek commands and reports hasNext/hasPrevious in single-item
  mode, so controllers and Bluetooth surfaces see skip actions;
  its seek-to-next/previous route through the bridge in
  single-item mode and keep the player's own seeks in gapless
  mode. The v1.1.18 Previous-always rule is unchanged.
- Pure mapping `SonoraLogic.mediaButtonNav` (press only, never
  the release) with a unit test.

Locked player design untouched. v1.1.7 onConnect fix untouched
(DEFAULT_PLAYER_COMMANDS accepted as-is; `playerCommands=`
tripwire kept).

## Gates

- Tests: 214/214 green (213 + mediaButtonNav).
- APK: `Sonora-v1.1.24.apk`, **14,018,390 bytes**, SHA-256 `78cbdad9f11dec4728ba020edcf951fbe705c92aba8c402db8f5a3f40ed796ce`.
- Dex proofs: `playerCommands=` tripwire present; media-button
  log line present.
- Not device-tested. Phone check: earbud double-tap goes to the
  next song, triple-tap to the previous song; single tap still
  plays/pauses.
