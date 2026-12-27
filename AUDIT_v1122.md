# Sonora v1.1.22 audit — public downloads + player Download icon

Date: 28 Nov 2026
Base: v1.1.21 (`a9cca08`)
Version: 1.1.22, versionCode 24

## User requests

1. Add a download option: songs download to local storage, show in
   the app, and play offline. The download button goes at the spot
   the karaoke mic used to occupy (right end of the quality-chip
   row), with a proper icon that suits the UI and an animation
   effect (design locked from the UI-matched mock round).
2. Offline songs must sit directly in the phone's storage, so the
   songs remain even if the app is deleted.
3. On Home, replace Most played with an offline songs list —
   clarified: songs downloaded in the Sonora app.
4. Add a few more customisation options in Settings, like pro
   apps offer.

## What changed

1. **Public storage (CacheManager rewrite).** Downloads are written
   through MediaStore into the public `Music/Sonora` folder
   (`IS_PENDING` while writing, published on completion), so the
   files survive uninstall. Records now store a `content://` URI
   (legacy file paths still resolve). Finished downloads from
   older versions migrate to Music/Sonora on first launch; a
   failed migration keeps the private copy. Interrupted downloads
   have their pending public item removed during reconcile.
   `WRITE_EXTERNAL_STORAGE` (maxSdk 28) added for pre-Android-10
   devices, requested alongside the read permission there.
2. **Player Download icon (NowPlayingScreen).** Sits at the right
   end of the quality-chip row; the chip stays centred. The glyph
   is the app's filled arrow-and-tray drawn directly: tap-drop
   animation, a thin accent progress line under the tray while
   downloading (the seek line's language), and an accent check
   with a small pop when done. Motion style and the system
   animator scale are respected. The icon is hidden entirely when
   the source does not allow downloading (never a dead control).
3. **Honest download states.** `CacheManager.enqueue` now returns
   a result. A Wi-Fi-blocked tap shows a waiting state in the
   player and "Waiting for Wi-Fi" in the track menu, instead of
   the old silent defer. Tapping while downloading cancels.
4. **Home Offline songs rail.** The Most played rail is replaced
   by Offline songs: DONE download records only (songs downloaded
   in Sonora), resolved and sorted A→Z like Library → Offline.
   Hidden when there are no downloads.
5. **Copy updates.** Library → Offline empty state and Settings →
   Downloads & Storage now name the Music/Sonora folder.
6. **Appearance customisation (Settings → Appearance).** The user
   asked for the whole app to feel customisable, so the options
   span every surface, all wired live: Startup tab (Home / Search /
   Library, with a Home fallback while the Library tab is hidden),
   Text size (Small / Default / Large via a root font-scale
   override), App font (Sans / Serif / Mono through the theme
   typography), Artwork shape (Rounded / Square / Circle for list
   and card artwork; the locked player artwork is untouched),
   Bottom bar labels on/off, Playlist grid columns (2 / 3),
   Library opens on (Songs / Offline — the nav re-tap reset also
   returns there), and Home rail toggles for the language chips,
   Recently played, Offline songs, and Liked Songs (hidden rails
   keep their data and return instantly when re-enabled).

## Limits (unchanged, stated to the user)

- Only sources with a download-permission signal can be saved:
  Internet Archive, Audius (`is_downloadable`), Jamendo
  (`audiodownload_allowed`). Online (Saavn) songs stay
  streaming-only — the unofficial API gives no download signal.
- The Wi-Fi-only setting (default on) still gates downloads; the
  player now shows the waiting state when it blocks.

## Checked clean

- PlaybackService session command handling untouched (v1.1.7
  onConnect fix and the `playerCommands=` tripwire intact).
- Locked C3c player design unchanged apart from the approved
  Download icon at the mic spot; action row stays
  Like / EQ / Queue / Info.
- Clear-cache-on-close still never touches downloads.
- Pure logic added with tests: file-name sanitising (extension
  taken from the URL path segment, not the host), download icon
  state precedence, progress fraction clamping, startup-tab
  mapping, text-scale mapping, artwork-corner mapping,
  grid-column mapping, library start-section mapping.

## Gates

- Unit tests: **213/213 green**.
- Manual build: `VERSION_CODE=24 VERSION_NAME=1.1.22 ~/workspace/manual-build/build-sonora.sh` — BUILD OK.
- APK: `Sonora-v1.1.22.apk`, **14,010,198 bytes**, SHA-256 `57988de7bfa0b921b28a9dc09d7076c7c563366632aaba2b3199eb23601842f7`.
- Dex proofs: `playerCommands=` tripwire present; `Music/Sonora`,
  `Offline songs`, `Startup tab`, `Artwork shape` strings present;
  `WRITE_EXTERNAL_STORAGE` capped at maxSdk 28.
- `aapt2 dump badging`: `com.sonora.audio`, versionCode 24, versionName 1.1.22, minSdk 26, targetSdk 34.
- Signer SHA-256 unchanged: `29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`.
- Not device-tested. Phone checks: download a downloadable-source
  song from the player icon; confirm the file sits in
  Music/Sonora; confirm it appears in Home → Offline songs and
  Library → Offline and plays offline; confirm the file survives
  uninstall; confirm the arrow-drop / progress-line / check
  animation states.
