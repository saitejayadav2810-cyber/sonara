# Sonora v1.1.29 audit — duplicate media buttons removed

Base: v1.1.28 (`cf242b9`). User screenshot report
(3 Dec 2026): notch media controls work well now, but two
Previous and two Next buttons show; remove the second pair
on the right side.

## Root cause

The media card showed the standard Previous/Next buttons
plus the pinned session-command buttons from the custom
layout. The session player already advertises the nav
commands in both timeline shapes and routes single-item
seeks through the bridge, so the pinned pair only
duplicated the standard pair.

## Fix

- Custom layout is now always empty; the pinned
  Previous/Next buttons are removed.
- Standard Previous/Next remain, routed through the
  session player seeks (bridge in single-item mode).

## Gates

- Tests: 216/216 green.
- APK: `Sonora-v1.1.29.apk`, **14,141,270 bytes**, SHA-256 `ed2d63485ac02fb1bc3d5c1fe43edd68682fe612cdee05a4c5de4fa9148be643`.
- Dex proof: `playerCommands=` tripwire present.
- Not device-tested. Phone check: one Previous and one
  Next in the notch card; both change songs.
