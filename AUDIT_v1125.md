# Sonora v1.1.25 audit — external-surface gap sweep

Base: v1.1.24 (`b2b50bf`). User order (3 Dec 2026): look for
gaps like the earbud gap. Audit scope: every surface that can
reach playback without going through the app's own buttons —
earbuds/Bluetooth, notification, lockscreen, external
controllers, system interruptions, screen-off playback.

## Gaps found and fixed

1. **Screen-off streaming could stall.** The player never set a
   wake mode, so the CPU could sleep during network playback
   with the screen off. Now `WAKE_MODE_NETWORK` (the WAKE_LOCK
   permission was already declared).
2. **Media notification never asked for.** POST_NOTIFICATIONS
   was declared but never requested at runtime, so on Android
   13+ fresh installs the media notification — and with it the
   lockscreen/shade controls — stayed hidden while playback
   worked. The app now requests it once at first launch.
3. **Play after stop/ended landed dead.** An external stop
   leaves the player IDLE and a finished queue leaves it ENDED;
   a bare play() does nothing in both states, on every surface
   including the app's own button. The session player's play()
   now prepares (IDLE) or seeks back to the current item's
   start (ENDED) first — pure decision in
   `SonoraLogic.playRecoveryAction`, unit-tested.
4. **Duplicate notification buttons risk (v1.1.24 side
   effect).** v1.1.24 made the standard Previous/Next commands
   always available while the single-item custom-layout buttons
   were still pinned — both sets could render. The custom
   layout is removed; standard buttons route through the
   session player's bridge-aware seeks in both modes.
5. **External controllers could replace the queue.** onConnect
   accepted the full default command set from every controller,
   so an external controller (Android Auto, Assistant, another
   app) setting media items would desync PlayerController's
   queue — the same bypass class as the earbud gap. Only
   Sonora's own controller now gets set/change-media-item
   commands; external controllers get transport commands only
   (play/pause/stop/seeks/repeat/shuffle/speed/state reads).
   The v1.1.7 rule is preserved: the own-app accept still uses
   DEFAULT_PLAYER_COMMANDS untouched, and the
   `playerCommands=` tripwire stays (now with the controller
   package logged).

## Checked, already correct

- Audio focus: handled (duck/pause on calls).
- Headphone disconnect: becoming-noisy pause on.
- Foreground-service permissions incl.
  FOREGROUND_SERVICE_MEDIA_PLAYBACK: declared.
- Lockscreen metadata: title/artist/album/artwork set on every
  media item.
- External repeat/shuffle changes sync back into app state via
  the controller listener.
- External seeks sync through position polling.

## Limits kept (by design)

- Playback resumption after process death is not offered:
  recents swipe is a full stop by user order, and resumption
  would resurrect playback after it. After a process kill,
  open the app once to restore the queue.
- Android Auto / Assistant queue-building is not a supported
  surface; external controllers are transport-only (gap 5).

## Gates

- Tests: 215/215 green (214 + playRecoveryAction).
- APK: `Sonora-v1.1.25.apk`, **14,022,486 bytes**, SHA-256 `2f2b34cfe0280efe0bd5f70b20acc661dbc26f3c2d44e54d6fc2b2ff38ddf90b`.
- Dex proofs: `playerCommands=` tripwire present; onConnect
  controller log present.
- Not device-tested. Phone checks: notification shows one
  Previous and one Next; play after queue end restarts;
  screen-off streaming keeps playing; notification permission
  prompt appears once if not granted.
