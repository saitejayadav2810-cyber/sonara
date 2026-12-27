# Sonora v1.1.23 audit — visible Download button + full-app customisation

Date: 28 Nov 2026
Base: v1.1.22 (`3b0134d`)
Version: 1.1.23, versionCode 25

## User report

After installing v1.1.22 the user reported the download button
was not added. Root cause: v1.1.22 hid the icon entirely for
sources that do not allow downloading. The user's everyday songs
come from the Online source, so the button never appeared in
normal use and the feature read as missing.

## Fix

The player Download icon now stays visible on remote songs whose
source does not allow saving, in a muted NOT_ALLOWED state. Its
tap shows "Online songs are streaming-only" instead of doing
nothing. Local tracks still hide the icon (the song is already
on the phone). Downloadable sources keep the full v1.1.22
behaviour: tap-drop, progress line, done check, Wi-Fi waiting
state, cancel on tap.

## More customisation (user order: fully customisable, all in Settings)

Nine more wired switches in Settings → Appearance, spanning
every surface: Your playlists on Home, Trending on Home,
Playlists by Mood on Home, Recent searches, Artist in lists,
Duration in lists, Player action labels, Swipe to skip (artwork
and mini-player), and Mini-player artwork. All default ON, so
the current look is unchanged until the user turns one off.

## Limit kept

Online (Saavn) songs remain streaming-only. The unofficial API
gives no download-permission signal, so Sonora does not save
those streams. Downloads stay limited to sources with a
download-permission signal (Internet Archive, Audius
`is_downloadable`, Jamendo `audiodownload_allowed`).

## Checked clean

- PlaybackService session command handling untouched.
- Locked C3c player design unchanged; the icon keeps the mic
  spot and the chip stays centred.
- Pure logic: download icon state precedence updated and tested
  (NOT_ALLOWED for remote non-cacheable, HIDDEN for local).

## Gates

- Unit tests: **213/213 green**.
- Manual build: `VERSION_CODE=25 VERSION_NAME=1.1.23 ~/workspace/manual-build/build-sonora.sh` — BUILD OK.
- APK: `Sonora-v1.1.23.apk`, **14,018,390 bytes**, SHA-256 `d71c0d092c8c63a7b49e056f21b87173e528ca70af2cc93a0615f81cb22bf8c3`.
- Dex proofs: `playerCommands=` tripwire present; streaming-only
  message and new Appearance labels present.
- `aapt2 dump badging`: `com.sonora.audio`, versionCode 25, versionName 1.1.23, minSdk 26, targetSdk 34.
- Signer SHA-256 unchanged: `29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`.
- Not device-tested. Phone check: play an Online song — the
  muted Download icon is visible at the chip row's right end and
  its tap shows the streaming-only message; play a downloadable
  song — the icon downloads as in v1.1.22.
