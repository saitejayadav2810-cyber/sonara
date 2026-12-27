# Sonora v1.1.33 audit — trending repeats and old songs fixed

Base: v1.1.32 (`bfe5e14`). User screenshot report
(16 Dec 2026): repeated songs in Telugu Trending
("Kevvu Keka" twice side by side, different artists)
and trending full of old songs only.

## Root cause

- Dedupe keyed on normalised title + primary artist, so
  the same title under another artist survived.
- Trending queries mixed old-leaning searches (folk,
  item, classical) into the carousel chunks, and the
  base query was the bare language term, which ranks
  all-time hits. No release year was mapped, so nothing
  could prefer new songs.

## Fix

- Strong trending dedupe on normalised title alone
  (parenthetical and feat. parts stripped, version
  markers kept), first occurrence wins, in carousel
  and See-all.
- Release year now mapped from the source DTO into
  AudioTrack.releaseYear and persisted in track
  payloads. Carousel and See-all prefer year >=
  currentYear-2; unknown year next; old songs demoted
  below, not removed.
- Trending queries re-weighted: latest/new/current-year/
  trending/top/chartbusters lead; folk/item/classical/
  remix/older-year queries are deep-tail only. Query
  rotation stays inside the new-leaning head. Base
  query is now "<language> latest songs".
- v1.1.32 daily rotation, pull-refresh rotation and
  recently-played demotion kept, applied inside
  cleanTrending after dedupe. Search-play queue uses
  the same cleaned trending holder.

## Gates

- Tests: 230/230 green (5 new: title dedupe Kevvu Keka
  case, feat/case merge, new-song bias, clean pipeline,
  old queries never lead carousel).
- APK: `Sonora-v1.1.33.apk`, **14,161,750 bytes**, SHA-256 `518d295531f7898e6f02fb058d065eba05c0fc7bf3b34b5b704b4e9c4b87b2ee`.
- Dex proof: `playerCommands=` tripwire present.
- Not device-tested. Phone check: pull-refresh Home;
  no repeated titles in Telugu Trending; new songs
  lead, old songs sit deep.
