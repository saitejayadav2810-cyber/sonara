# Sonora v1.1.31 audit — mega gap-fix update

Base: v1.1.30 (`862a80b`). User order (16 Dec 2026): fix
all gaps possible versus Spotify-class apps; no podcasts
or audiobooks. Sleep timer and playback speed UI excluded
by user order (16 Dec 2026 18:35 IST) — not added.

## Fixed

Playback sequence:
- Play next order preserved: repeated Play next keeps tap
  order inside a manual queue block after the current song.
- Add to queue priority: manual songs join that block and
  play before the remaining context, not at queue end.
- Shuffle bag (single-mode): no song repeats until every
  queue song has played once in the cycle.
- History Previous: in shuffle, Previous returns to the
  song that actually played before.
- Buffering stall watchdog: same track BUFFERING over 12 s
  with playWhenReady and no position advance gets one
  forced stream refresh, else skips to the next song;
  logged in Diagnostics.
- Stream error retry budget raised from one to two refresh
  retries before skipping.
- Queue sheet shows "Next in queue" manual-block count and
  a "Playing from" context label (Search · then Trending,
  Autoplay · Trending).
- Autoplay similar at true queue end: trending songs append
  and playback continues; Settings toggle, default ON.

Settings and data:
- Data saver toggle: Online streams cap at 96 kbps.
- Autoplay similar toggle in Downloads & Storage.
- Library sort options: A-Z, Recent, Duration, Artist
  (persisted).
- Playback timeline in Diagnostics & About: last 10 songs.
- Update check line showing current version (no fake
  server check; builds arrive as APK files).

Already present, verified in code: offline-only mode
enforced in repository and Home; Wi-Fi only downloads
enforced in CacheManager; downloads/storage size line in
Settings; search duplicate cleanup via dedupeSongs;
version line in About.

## Skipped, with reasons

- Podcasts and audiobooks: excluded by user order.
- Sleep timer UI and playback speed UI: excluded by user
  order (engines remain dormant, untouched).
- Explicit-content filter: no explicit metadata exists in
  any source payload; nothing honest to filter on.
- Account, cloud sync, social, cross-device control: no
  server; lifetime-free rule.
- Main catalog offline downloads: no download-permission
  signal from the unofficial source; streaming-only rule.
- Cast, Android Auto, spatial audio, karaoke, true
  overlap crossfade, recommendations engine: separate
  builds, not safe inside this update.
- Gapless-mode shuffle order stays ExoPlayer-owned; the
  shuffle bag covers single-mode advance.

## Gates

- Tests: 222/222 green (3 new pure-logic tests).
- APK: `Sonora-v1.1.31.apk`, **14,157,654 bytes**, SHA-256 `3abb918d6f7e46087413ce2c4b3a7c048cf4f6f976c66b41a83049d37747d4e8`.
- Dex proof: `playerCommands=` tripwire present.
- Locked rules intact: v1.1.7 onConnect, C3c player,
  search = tapped + trending, Previous always previous,
  recents swipe full stop, Online streaming-only, brand
  hidden except Settings, Music/Sonora downloads.
- Not device-tested. Phone checks: Play next twice keeps
  order; Add to queue plays before context; shuffle does
  not repeat early; queue end continues with trending.
