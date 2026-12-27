# Sonora v1.1.20 audit — stable inspection

Date: 27 Nov 2026
Base: v1.1.19 (`12377c3`)
Version: 1.1.20, versionCode 22

## Scope

Stable-version inspection across playback-adjacent UI, queue handling, search lists, settings dialogs, theme/dialog consistency, lazy-list identity, touch targets, and pure logic tests. The locked player design and the v1.1.7 Media3 session command fix remain untouched.

## Findings fixed

1. Queue duplicate-key risk: the queue LazyColumn keyed rows by track id plus hash code. The same track queued twice could produce duplicate keys. Rows now use `SonoraLogic.queueItemKey`, which adds the track occurrence number, and a unit test covers duplicate tracks.
2. Lazy-list identity: Search source chips, recent searches, genre rows, category chips, and Settings headings now use stable keys.
3. Queue drag target: the drag handle touch target is now 48dp.
4. Diagnostics dialog actions: Copy and Share stay on one row, Close moves below them, reducing crowding on narrow screens.
5. Recent-search clear action: vertical padding increased for a safer touch target.

## Checked clean

- Existing v1.1.19 route-aware Equalizer gate tests remain in place.
- Audio info, diagnostics, and licenses dialogs already use Sonora surface/text/accent tokens.
- Main track, album, artist, playlist, and library lists already use stable keys.
- No GlobalScope or runBlocking usage was found in app code.
- PlaybackService session command handling was not changed.

## Gates

- Unit tests: **204/204 green**.
- Manual build: `VERSION_CODE=22 VERSION_NAME=1.1.20 ~/workspace/manual-build/build-sonora.sh` — BUILD OK.
- APK: `Sonora-v1.1.20.apk`, **13,981,526 bytes**, SHA-256 `755eacdd97e7e3fa5e07aae16c78b3ad25bd34eef273d1602e32ecfbb4ef48a1`.
- `aapt2 dump badging`: `com.sonora.audio`, versionCode 22, versionName 1.1.20, minSdk 26, targetSdk 34.
- `apksigner verify`: same debug signer, SHA-256 `29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`.
- `zipalign -c -p 4`: OK.
- Dex closure gate passed: 21,766 dex classes, 13,551 visited from 66 seeds, no missing classes.
- Dex proof: `queue_missing_`, `eq_effects_enabled_`, and `playerCommands=` strings present; no `.so` entries in the APK.
- Drive: Sonora Project folder file `144sGFLaM_286U0BM0vfA3XL_z9dcPZKP`; Drive size matches local size; anyone-with-link reader permission verified.

## Phone checks

1. Queue the same song twice, open Queue, reorder rows, and confirm no crash or row jump.
2. Open Search with recent searches, clear them, and confirm chips and genre cards still respond correctly.
3. Open Settings → Diagnostics log and confirm Copy, Share, Close, and Clear log are readable without crowding.
4. Confirm the v1.1.19 Equalizer route behaviour still holds on Speaker and headphones.
