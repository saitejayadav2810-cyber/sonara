# Sonora v1.1.34 (code 36) — Audit

Date: 24 Dec 2026. Not device-tested; user's phone is the test device.

## User orders in this build
1. Movies category (design approved from his Home screenshot).
2. Search/trending play loop fix, corrected by user: Search tap plays
   the tapped song, NEXT jumps to the Trending list and loops through
   it; Trending tap loops the displayed trending list.
3. Trending: realtime hits, no very old songs.
4. Crossfade at song ending + starting.
5. Strong duplicate elimination (same song, different pic/title/details).

## 1. Movies category
- Home: "<Language> Movies" section AFTER Recently played, BEFORE
  "<Language> Trending Songs", same black/gold poster cards
  (poster, movie name, "year · N songs"), gold "See all".
- Movies page: 3-column grid grouped by release year, newest first
  ("2026 · New Releases", 2025, ...; unknown year last as
  "More movies"), in-page movie-name search, pull-to-refresh,
  language follows the Home chip, loading/empty/offline states.
- Data: movie = Online album. Latest/new-release/current+previous
  year album queries per language (SonoraLogic.movieQueriesFor),
  concurrent failure-isolated fetch, title dedupe, pure year
  timeline sort (year desc, unknown last; no rotation/demotion).
  AlbumInfo gained year + language (mapped in DtoMappers.saavnAlbum).
  Feed cached per language+day like trending (HomeFeedState.movies).
- Tap movie (rail or page) opens existing album detail as the movie
  playlist: poster header, name, "year · N songs · language",
  Play All + Shuffle, song list; song tap queues movie songs in
  order and loops.

## 2. Search -> Trending loop + Trending loop
Root causes of the old unreliable loop, fixed:
- Queue was built async and swapped in later; a generation bump or
  timeline desync silently dropped the extension.
- Empty trending holder waited 3 s, then fell back to the
  search-context queue (search results order — the reported bug).
- No wrap at the trending end; autoplay-similar jumped elsewhere.

Now:
- Search tap: [tapped] + trending built SYNCHRONOUSLY from the loaded
  Home holder in the tap itself (loop start index 1). Cold holder:
  tapped plays now, one trending fetch, loop queue swaps in.
  searchContextQueue deleted; no fallback exists.
- Next from tapped = trending[0]; trending plays in displayed order;
  last trending wraps to first trending (tapped song not replayed);
  Previous from first trending returns to the tapped song; Previous
  from tapped wraps to last trending. Tapped song removed from the
  trending tail by id + fingerprint (no immediate repeat).
- Trending tap (carousel + See-all): queue = displayed list from
  tapped index, loops last->first, Previous wraps first->last,
  no autoplay-similar jump (loop contexts never fire autoplay).
- Loop is queue-context repeat-all: effective repeat pushed to the
  player for that queue only; user's repeat setting/UI untouched;
  repeat-one still wins. Manual Next/Previous on player, mini-player,
  notification and earbuds all wrap (service nav routes to the same
  controller next/previous; gapless wrap steps seek directly).
  Natural song-end wraps in both gapless (effective repeat +
  ENDED safety recovery to loop-start) and single-item mode
  (advanceSingle to loop-start).
- Manual queue block (Play next / Add to queue) still plays first
  in tap order, then the loop context resumes. Manual songs stay in
  the queue order for later loop passes.
- Shuffle: shuffle bag unchanged; loop wrap applies in sequential
  mode; shuffle Previous history unchanged.
- Queue sheet: "Playing from <label>" + "Up next: ... (loops)"
  showing true next order including wrap.
- Loop surfaces: Search (->Trending), Trending carousel + See-all,
  Home carousels (Recently played, Offline, Liked, Local favorites,
  Jamendo), Home search results, Library lists, album/movie detail,
  artist detail, playlist detail, restored queue. Every list tap
  queues that list in displayed order and loops it.

## 3. Trending realtime hits, no very old songs
- Source: the Online mirrors expose no charts route (songs/search/
  albums/artists/playlists only, verified from API docs), so the
  realtime chart source is the catalog's own editorial chart
  playlists: playlist search for "<language> top 50 / chartbusters /
  weekly top songs / trending songs / top songs", keep chart-named
  playlists (isChartPlaylistName rejects old/evergreen/classic/90s/
  retro/best-of names), fetch up to 3 chart playlists' songs in
  chart order. DiagLog records "trending source=chart playlists"
  or "latest queries fallback" + chart playlist names.
- Strict freshness (freshTrending): releaseYear older than
  currentYear-2 is DROPPED, not demoted, in carousel and See-all.
  Unknown-year songs survive only from the chart list, capped at
  1 per 3 dated songs. Fallback = latest/new queries + same strict
  filter (unknown dropped). Old-song queries (folk, item, classical,
  remix, older-year) removed from trending entirely.
- Rotation/recent-demotion retained, inside fresh hits only.
- Movies: year sections keep older years as their own timeline
  sections (by design); new releases lead.

## 4. Crossfade
- Shipped type: SMOOTH VOLUME crossfade (fade out last N s, fade in
  first N s), NOT true overlap. True overlap needs a second player
  inside the Media3 session and risks notification/earbud/queue/
  watchdog stability; volume crossfade is safe on the single player.
- Default ON at 4 s (Settings -> Playback & Audio -> Crossfade,
  Off/2/4/6/8/10/12 s; an explicitly stored choice still wins).
  Crossfade on keeps the existing single-item timeline mode
  (gapless off while crossfade on, as before).
- Natural transitions only, including loop wrap. Manual
  Next/Previous/tap: immediate full volume, no fade. Repeat-one:
  no fade. Player volume only — EQ/ReplayGain/DSP gains untouched,
  volume restored to 1 outside fade windows. Pure timing logic in
  SonoraLogic.crossfadeVolume / crossfadeActive, unit-tested.

## 5. Fingerprint duplicate elimination
SonoraLogic.isSameSongFingerprint / dedupeSongs, applied at:
trending merge (carousel + See-all chunks), search results merge,
Home search append, movie/album song list, queue construction
(search tapped + trending tail), Recently played rail.
Rules (conservative, documented in code):
- Base title hard-normalised: lowercase, punctuation and
  parenthetical/bracket parts stripped, feat/ft cut,
  "from <movie>" tail cut, version words removed from base but
  remembered as markers. Artist tokens order-free.
- Same base title + duration within 3 s (or unknown) = duplicate,
  whatever the picture/artist details.
- Same base title + duration 3-5 s apart = duplicate only with
  artist overlap.
- Similar title (token Jaccard >= 0.8 or edit similarity >= 0.85)
  + artist overlap + duration within 3 s/unknown = duplicate.
- Duration > 5 s apart AND no artist overlap = keep both.
  Remix/version with clearly different duration (> 3 s) and
  different markers = keep separate.
- Best copy wins the first-occurrence slot: artwork present, newer
  year, higher bitrate, album key.
- DiagLog counts duplicates removed (search, album, trending
  fallback fetch vs kept).
- Two pre-v1.1.34 tests updated to the new user rule: version
  variants at equal duration merge; same title+duration with
  different artist details merges.

## Locked rules preserved
v1.1.7 onConnect fix untouched (own controller
DEFAULT_PLAYER_COMMANDS, playerCommands= log in dex), C3c player,
no sleep timer/speed UI, no podcasts/audiobooks, Online brand
hidden except Settings > Online Sources, Online downloads
streaming-only, Previous always previous song, recents swipe full
stop, lifetime-free only.

## Tests / build
- Tests: 251/251 (21 new: search loop, trending loop, upcoming wrap,
  manual priority, effective repeat, movies dedupe/group/queries,
  movie queue, freshness drop, chart order + unknown cap, chart
  name rule, no old queries, crossfade curve + skip conditions,
  fingerprint x6).
- APK: 14,190,422 B, SHA-256 b9e95fbd32d740cd50546d961dc9405f08247460c24ca1f8997d5231ebfc5526, aapt2 versionCode 36 / versionName 1.1.34, dex contains playerCommands=, signer 29650e04... (same debug signer)
- Drive: 1rznJYnBersxTHwpqb-VA3lyUWdFZy3FG (anyone-reader verified), https://drive.google.com/uc?id=1rznJYnBersxTHwpqb-VA3lyUWdFZy3FG&export=download
- Git: sonora 9b9c962 + audit-final commit, mirror b9855b0 + audit-final commit

## Phone checks
1. Home: Telugu Movies section after Recently played; See all ->
   year sections, newest first; tap movie -> songs, Play All.
2. Search a song, tap it: next song is Trending first song; let
   trending end / press Next at last trending: wraps to first
   trending. Previous from first trending returns to searched song.
3. Trending tap: plays in displayed order, wraps last -> first.
4. Trending list: no very old songs; duplicates gone.
5. Crossfade: song ending fades out, next fades in (4 s default);
   manual Next is immediate full volume.
