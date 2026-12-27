# Sonora v1.1.32 audit — trending rotation fix

Base: v1.1.31 (`c56ace3`). User report (16 Dec 2026):
trending list never changes, same sequence every time.
Approved: "Fix trending rotation in new update".

## Root cause

Fixed trending queries in fixed order, always page 0;
per-language feed cache plus fetch stamps prevented
refetch on tab return; pull-to-refresh refetched the
identical fixed search and returned the identical
sequence.

## Fix

- Daily rotation seed (epoch day + persisted pull-refresh
  count) drives a deterministic seeded shuffle of the
  trending carousel and the See-all first chunk. Stable
  within one day+refresh; new order every day and every
  pull-refresh.
- Trending query order rotates with the seed, and the
  hardcoded year queries re-base on the current year so
  new releases surface.
- Recently played songs demote to the end of trending
  (kept, not removed).
- Home feed stamps and the per-language cache are
  day-keyed, so a new day refetches instead of serving
  yesterday's sequence.
- Search-play queue keeps using the rotated trending
  holder list (tapped + trending rule unchanged).

## Gates

- Tests: 225/225 green (3 new rotation tests).
- APK: `Sonora-v1.1.32.apk`, **14,157,654 bytes**, SHA-256 `3db93e06e85a6fa55f07fcd4542d77868bdc571c7b488be2b95263b4eb9fdb37`.
- Dex proof: `playerCommands=` tripwire present.
- Not device-tested. Phone check: pull-refresh Home and
  confirm trending order changes; next day order changes
  again; tab return same day keeps order stable.
