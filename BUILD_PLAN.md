# Sonora Audio — Build Audit and Plan

Prepared 22 Nov 2026 from the uploaded specification
`Sonora_Audio___Technical_Build_Specification_23_mb11.md`.
Status: **COMPLETE — v1.1.2 (versionCode 4) built and delivered 23 Nov 2026.**
v1.0.0 (Phases 1–5) shipped 22 Nov 2026; v1.1.0 added Phases 6–9
(DSP/EQ/ReplayGain/routing, offline caching, lyrics, complete
Settings, backup/restore, diagnostics, final audit) plus the Phase 5
gap-audit. v1.1.1 fixed the search burst/timeout bug and added
Archive albums + Home Telugu Movie Playlists. v1.1.2 adds a
JioSaavn source (unofficial public API mirrors with failover,
320kbps full streams — the catalog that actually carries Telugu
film music), a Telugu-first Home, and a survey of other public
music APIs (Deezer/SoundCloud/Spotify/FMA/ccMixter/Musopen all
fail the no-key + full-track + quality gates; verdicts in
README.md). 65 unit tests passing; APK debug-signed with the
v1.0.0 signer. Per-phase detail, deviations and honest limits:
see README.md.
A Gradle mirror for GitHub Actions lives in
`~/workspace/sonora-audio-android`.

## What the specification asks for

- Native Android hi-res audio player: Kotlin, Jetpack Compose, Material 3,
  AndroidX Media3 (ExoPlayer + MediaSessionService).
- Local playback: FLAC, WAV, ALAC, MP3, OGG, OPUS, M4A from MediaStore,
  with embedded artwork, sample rate / bit depth / bitrate and ReplayGain tags.
- Four catalog sources behind one `AudioCatalogSource` interface:
  Local, Internet Archive, Jamendo, Audius.
- Room database with 9 entities: Track, Playlist, PlaylistTrackCrossRef,
  Favorite, History, Queue, CachedTrack, EqPreset, SearchHistory.
- DSP: float audio output, custom 10-band biquad equalizer (31 Hz–16 kHz,
  −12 to +12 dB), auto-preamp, ReplayGain (Off/Track/Album), crossfade 1–12 s,
  per-output EQ presets (Speaker / Wired / Bluetooth / USB DAC),
  Android 14+ USB DAC bit-perfect mode, AutoEq `.txt` import.
- Screens: Home, Search, Library (6 tabs), Album detail, Artist detail,
  Now Playing (Palette gradient, synced lyrics), Queue sheet, Equalizer,
  Settings (8 sections, DataStore-backed), plus Track Options sheet,
  Audio Info dialog and Sleep Timer sheet.
- Extras: WorkManager offline caching, LRCLIB + local `.lrc` synced lyrics,
  JSON backup/restore via Storage Access Framework, diagnostics log viewer.
- 9 build phases, each gated on
  `./gradlew assembleDebug testDebugUnitTest lintDebug`.

## Environment check (verified 22 Nov 2026)

| Item | Spec | This build machine | Verdict |
| --- | --- | --- | --- |
| Media3 version | "Media3" (unpinned) | Latest stable is **1.11.1** (11 Nov 2026, developer.android.com) | Use 1.11.1 |
| Media3 artifacts | Google Maven | dl.google.com reachable, AAR download verified (HTTP 206 partial) | Downloadable |
| Android SDK | Compile/Target 35 | Only android-34 platform + build-tools 34.0.0 installed | SDK 35 platform must be downloaded, or target 34 |
| Kotlin | 2.x | kotlinc 2.0.21 in the manual-build tools | OK |
| Build system | Gradle KTS + Version Catalog + KSP (Room, Hilt) | Gradle cannot run here (sandbox proxy breaks JVM downloads, same limit recorded for Kharcha Book / ReportBuddy). Builds use the proven manual pipeline: aapt2 + kotlinc + Compose plugin + d8 + apksigner | **Deviation needed — see below** |
| Local dependency cache | — | Compose 1.7, Material 3 1.3, Room 2.6.1 runtime, DataStore, Navigation Compose already cached; Media3, Coil, Retrofit/OkHttp, WorkManager not yet cached | Download via curl (proxy-safe) |

## Deviations the manual pipeline forces (same as Kharcha Book / ReportBuddy)

1. **No Gradle, no KSP, no Hilt.** Dependency injection is hand-wired
   (a single `AppContainer`), and Room generated implementations are
   hand-written stubs — or framework SQLite is used behind the same
   repository interfaces. The spec's Gradle gate commands are replaced by
   the manual pipeline's equivalent gates: kotlinc compile with zero
   errors, unit tests via the existing test runner, and the dex
   transitive-closure check.
2. **Target SDK 34 instead of 35** unless the android-35 platform can be
   downloaded cleanly first (will be attempted in Phase 1; USB DAC
   direct-profile APIs are API 34+, so bit-perfect detection still works
   on 34).
3. Everything else in the spec — package structure, models, DSP math,
   source interfaces, screens, settings — is implementable as written.

## Recommended build order

Follow the spec's 9 phases, but deliver a usable APK early:

- **v1.0.0 (Phases 1–4):** scaffold, design system, 4-tab navigation with
  persistent mini player, local MediaStore scan + library, Media3 playback
  service with notification controls, Now Playing, queue with
  process-death restore. This is the first installable delivery.
- **v1.1.0 (Phase 5):** Internet Archive + Jamendo + Audius sources,
  unified search. Jamendo/Audius stay disabled until keys are supplied
  in `local.properties` (spec's own fallback rule).
- **v1.2.0 (Phase 6):** 10-band EQ, ReplayGain, per-output presets, AutoEq.
- **v1.3.0 (Phases 7–8):** offline caching, lyrics, sleep timer,
  detail screens, full settings, backup/restore, diagnostics.
- **v1.4.0 (Phase 9):** bug-prevention audit (Section 7 of the spec),
  release configuration.

Package name follows the spec: `com.sonora.audio`.
Source will live in `~/workspace/sonora/`, build script in
`~/workspace/manual-build/build-sonora.sh`, following the ReportBuddy
pattern, with a full-context README in the repo.
