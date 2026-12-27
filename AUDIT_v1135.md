# Sonora v1.1.35 (code 37) — Audit

Date: 24 Dec 2026. Not device-tested; user's phone is the test device.

## User verdict on v1.1.34 + correction
Screenshot: Telugu Movies grid full of single-song items, every card
"2026 · 0 songs". Correction: even 1 song is OK, but the list must
properly contain ALL movie songs AND private/independent songs, and
the section moves to LAST in Home. Crossfade must slow volume down
at song ending and slowly increase after new song starts — fix proper.

## 1. Movies & Private Songs — root cause + fix
Root cause (live-verified 24 Dec 2026, saavn.vercel.app): album
SEARCH objects carry NO song-count field (keys: artists, description,
explicitContent, id, image, language, name, playCount, type, url,
year). Mapper read songCount/songs, both absent → 0 everywhere.
Album DETAIL objects carry a songs array (real count).

Fix:
- DtoMappers.saavnSongCount: songs/list array, songCount, song_count,
  totalSongs, count (int or string). 0 = unknown.
- SaavnSource.moviesBroad enriches real counts: candidates deduped,
  junk titles out, newest first, cap 140, detail fetch concurrent in
  chunks of 10, 10 s timeout each, in-process count cache. Unknown
  after fetch stays 0 and clean pipeline drops it.
- cleanMovies: trackCount >= 1 kept (1-song movie/private OK, shows
  "1 song"), 0/empty dropped — a card never shows "0 songs".
  Only true compilations drop (jukebox/best of/chartbusters/top 50/
  nonstop/mashup/Valentine-special/collections, year-prefixed
  compilation titles). Devotional/private singles kept.
- Queries cover private/independent: "<lang> private songs",
  "independent songs", "latest private album", "new single <year>",
  "private album <year>" merged with movie queries, deduped,
  pure year timeline newest first.
- Display clean: 'Veera Veera (From "O.M: Operation Mole - Telugu")'
  shows title "Veera Veera", meta "2026 · 1 song · O.M: Operation
  Mole - Telugu".
- Naming: "<Language> Movies & Private Songs" Home rail + See-all
  page; header "<N> albums • Movies & private songs • New first";
  search hint "Search movie or private song".
- Placement: LAST Home section (after Trending, Movie Playlists,
  Moods, Offline, Favorites, Liked, Jamendo).

Live sample with new logic (24 Dec 2026, Telugu, 129 candidates,
129 with real counts before title dedupe; first shown):
2026 · 4 songs Euphoria; 2026 · 7 Palle Gootiki Pandagocchindi;
2026 · 6 Harudu; 2026 · 4 Jagannath; 2026 · 2 Kaalagamanam;
2026 · 1 Veera Veera; 2026 · 1 Basinga Balaalu;
2026 · 1 Endhayya Saami; 2026 · 1 Ruku Ruku Rukmini;
2026 · 1 Aaya Sher; 2026 · 4 Alias Rukmini (further down).

## 2. Crossfade proper
Why v1.1.34 was not felt: 4 s linear fade, 150 ms poll, fade-in
triggered by position on every start (manual-skip suppression could
cancel it), and a previously stored Off/4 s setting survived the
default change.
Fix, user definition exactly — volume slowly decreases at song
ending, slowly increases after new song starts:
- Default ON 6 s; one-time migration sets existing installs to 6 s,
  then Settings choice (Off/2/4/6/8/10/12 s) wins forever.
- Cosine ease curve, 100 ms poll, near-zero (0.02) at ending/start.
- Fade-in armed ONLY by natural transition (advanceSingle incl.
  loop wrap + search->trending jump); manual Next/Previous/tap
  immediate full volume; seek cancels fade-in + restores; pause
  restores sane volume, resume continues armed fade-in by position;
  repeat-one no fade; short songs scale fade to half length;
  duration falls back to track metadata; volume restored to 1.0
  after fade-in / on interruption; DiagLog fade out/in/done.
- Volume-only; EQ/ReplayGain/DSP untouched. Still not true overlap
  (single player, stability) — volume slow-down/slow-up as asked.

## Locked rules preserved
v1.1.7 onConnect fix, C3c player, no sleep/speed UI, no
podcasts/audiobooks, Online brand hidden except Settings, Online
streaming-only downloads, Previous-always, recents full stop,
lifetime-free, search-tap->trending loop, chart trending + old-drop
+ fingerprint dedupe.

## Tests / build
- Tests: 255/255 (4 new: 1-song kept/0 dropped/private kept/clean
  title, private queries, song-count fields, crossfade ease/short/
  armed).
- APK: 14,194,518 B, SHA-256
  d09b48d35e74079bae283c00ade60b77a59149feeb8199e61dcc1e9a2913a10d,
  aapt2 versionCode 37 / versionName 1.1.35, dex contains
  playerCommands=, signer 29650e04... (same debug signer).
- Drive: 1t80U7wXHAtwVXfzNmdW5h8uUg8fJzCWK (anyone-reader verified), https://drive.google.com/uc?id=1t80U7wXHAtwVXfzNmdW5h8uUg8fJzCWK&export=download
- Git: sonora + mirror commits below in delivery report

## Phone checks
1. Home bottom: Telugu Movies & Private Songs last section; cards
   show real counts (1 song / 4 songs...), never 0 songs.
2. See all: year sections, movie + private albums/singles mixed by
   year; search works; tap opens songs and plays.
3. Crossfade: last 6 s volume slowly goes down, next song volume
   slowly comes up; manual Next immediate full volume.
