# Sonora v1.1.36 (code 38) — Audit

Date: 24 Dec 2026. Not device-tested; user's phone is the test device.

## User verdict
Movies list was random: song names taken as movie names. Ordered:
web structure research, plan, prototype, fix, build.

## Root cause
Album SEARCH returns single-song albums named after the SONG
(album.name == song name for singles). v1.1.34/35 treated album
search results as movies, so song names became movie names.

## Proven structure (implemented)
Song-first pipeline:
1. Fetch SONGS: chart playlists + latest/new/trending/top/
   movie/private song queries per language (limit 50 each,
   concurrent, failure-isolated) — ~80-120+ unique songs.
2. Classify each song (SonoraLogic.classifySongMovie):
   - Title contains (From "Movie") -> that movie (language /
     soundtrack suffixes stripped, html entities decoded).
   - Else album name differs from song name -> album is movie.
   - Else private/independent single.
   - Compilation albums (trending/vibes/hits/top/collection...)
     without a From-movie: dropped.
3. Group by normalised movie key: "Ranabaali", "Ranabaali -
   Telugu", "The Paradise (Telugu)", "Peddi - Telugu" merge to
   ONE card. Songs inside fingerprint-deduped (Chikiri Chikiri
   variants = 1).
4. Card: real movie name, poster from grouped songs, year =
   max song year, count = grouped unique songs raised to full
   album-detail count when seed album fetchable; never 0.
5. Tap movie: album detail songs merged with grouped songs
   (fingerprint deduped); fallback grouped + movie-name song
   search filtered to that movie. Play All/Shuffle/loop as before.
6. Private songs: separate "Private Songs" section on See-all
   page after movie year sections, labelled "Private · year ·
   N song(s)", never mixed into movie grid or Home rail.
   Junk private filtered (Trending Version / DJ Remix /
   Instagram Trending spam); genuine singles kept.
7. Year sections newest first; old movies in their year section
   deep down, never New Releases. Home rail (LAST section)
   newest movies only. In-page search covers movie + private
   names. Cache per language+day (existing holder stamps);
   pull-refresh refetches songs and regroups.

## Live sample (24 Dec 2026, saavn.vercel.app, 242 songs fetched)
First Telugu movie cards (year · grouped songs · name):
2026 · 3 · O.M: Operation Mole; 2026 · 2 · Reality;
2026 · 1 · Ranabaali; 2026 · 1 · Dada; 2026 · 3 · The Paradise;
2026 · 2 · Alias Rukmini; 2026 · 1 · Yellamma;
2026 · 1 · Jailer 2; 2026 · 1 · Peddi;
2026 · 1 · Vishwanath & Sons; 2026 · 1 · Andhra King Taluka;
2026 · 1 · The Rajasaab; 2026 · 1 · Irumudi;
2026 · 1 · Dacoit; 2025 · 1 · Dude.
(53 movie groups total in sample; counts rise from album
detail in-app.)
First private: Basinga Balaalu (2026) kept; junk dropped e.g.
"Hyderabad Butto Trending Style", "Nannaku (Trending Version)",
"Kottu Kottu Kottu Mama (Version 1 Trending Dj Song 2024)".

## Locked rules preserved
v1.1.7 onConnect fix, C3c player, no sleep/speed UI, no
podcasts/audiobooks, Online brand hidden except Settings,
Online streaming-only downloads, Previous-always, recents full
stop, lifetime-free, search-tap->trending loop, chart trending
old-drop, fingerprint dedupe, crossfade 6 s volume,
Movies & Private Songs LAST Home section.

## Tests / build
- Tests: 260/260 (5 new v1.1.36 grouping tests; 3 older movie
  tests updated to song-first structure).
- APK 14,202,710 B, SHA-256 e0c53b3d584b8b0aec285abc775b941e46e1c667faea9acd500b8c695eb1b41c, aapt2 code 38/name 1.1.36, dex playerCommands= present, same signer 29650e04…
- Drive 1KtiAqKeo0bPBrJhiWFIAYI9SaaVX-ZgU anyone-reader verified. Git sonora 1655e89, mirror 1991148 (+ audit-facts commit).
