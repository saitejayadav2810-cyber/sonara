# Sonora — change list for the next single build (v1.1.8)
Collected in discussion with Sai Teja, 23 Nov 2026 (after v1.1.7 playback fix confirmed
working on his phone). NOTHING builds until he closes the list. Then ONE new version
with everything. The 4 app-wide UI variations (player + EQ, pro features) are being
drawn in parallel — his pick sets the visual language; this list sets the features.

## His change items (in his order)
1. OWN PLAYLISTS ON HOME (23 Nov 21:32): playlists HE creates in the app must appear
   on the Home screen (his own created playlists section on Home — not only
   JioSaavn/online playlists).
2. ADD TO PLAYLIST IN THE PLAYER SCREEN (his screenshot 23 Nov 21:33, Now Playing
   playing "Sharanam Ayyappa"): the Now Playing screen itself must carry an
   "Add to playlist" option (overflow menu and/or action row — placement follows the
   UI variation he picks) so he can add the playing song without leaving the screen.
3. ADD-TO-PLAYLIST POPUP REDESIGN (his screenshot 23 Nov 21:33): the current popup
   is "very basic, not fits to UI" — plain dialog, bare text rows, unstyled input.
   Redesign to the app's UI standard: proper header, playlist rows with cover art +
   song counts, styled new-playlist field + create action, correct spacing/radius/
   theme colours in both modes.
4. PLAYER PLAYLIST CONTROL MUST BE UNMISTAKABLE (23 Nov 21:41): after the first
   mock fix he still found "no option to add playlist in any 4" — the small
   "Playlist" chips/buttons did not read as the feature. The player screen needs a
   CLEAR, fully-labelled "Add to Playlist" control in the main action area (full
   text, not a tiny chip), and creating a NEW playlist must be reachable from it
   (the redesigned popup carries the create option).
5. NO SPEED CHANGER ON THE PLAYER SCREEN (23 Nov 21:41): remove the Speed control
   from the Now Playing screen in all variations and in the build. (Speed leaves
   the player screen; do not surface it there in any form.)
6. NO PRO FEATURES — PROPER UI ONLY (23 Nov 21:49): he dropped the whole pro-feature
   set (spectrum, peak meters, parametric Freq/Q, compressor, stereo width, A-B
   loop, pitch, route chip, RG tag). Player variations are redone CLEAN with only
   the core set: artwork, title/artist/album, quality chip, seek + times,
   shuffle/prev/play/next/repeat, Like / EQ / Queue / Info, and the big
   full-width "Add to Playlist" button. Focus = a proper, polished UI.
7. NO TIMER ON THE PLAYER SCREEN (23 Nov 21:49): remove the Timer (sleep timer)
   action from the Now Playing screen too — player action row is Like / EQ /
   Queue / Info only.
8. PLAYER PICK = C3 "Clean Minimal" (23 Nov 21:53) with two changes:
   a. ARTWORK LIKE THE CURRENT APP: the song image must be presented the way the
      current player (PV3) shows it — large and immersive — NOT C3's small centred
      card. Keep C3's clean minimal layout otherwise.
   b. PLAY/PAUSE BUTTON MORE ANIMATED: a stronger, clearly visible play/pause
      animation (pulse/halo/scale) than the current subtle one.
   c. PLAY BUTTON REFINEMENT (23 Nov 21:55, on the C3b preview): the button a
      LITTLE SMALLER, and its colour must MERGE with the UI — the loud saturated
      green disc "is looking odd now". Blend it into the screen's palette (soft,
      artwork-harmonious treatment), keep the pulse animation, subtler.
      → DONE in preview c3c (62px frosted warm-glass button, muted amber accents).
      PLAYER DESIGN APPROVED by him 23 Nov 21:57 ("super fix it") — C3c is the
      locked player design.
9. LIKE BUTTON ANIMATION (23 Nov 21:57): add one animation to the Like button on
   the player (a heart pop/burst on tap, in the same tasteful register as the
   play-button pulse).
10. CINEMATIC APP-OPENING ANIMATION — DROPPED (23 Nov 22:00): 3 previews were made
    (~/workspace/your_files/sonora-splash-mock/), he said "skip animation, build
    our requirements for now". NOT in v1.1.8. Previews stay on file if he returns
    to it.

BUILD ORDER (23 Nov 22:00): build items 1–9 now as v1.1.8.

## DONE — v1.1.8 (versionCode 10) delivered 23 Nov 2026
Items 1–9 all built; item 10 (splash) dropped, not built. Player rebuilt to the
locked C3c design; Add-to-Playlist popup redesigned; "Your playlists" section on
Home; Speed/Timer/pro features off the player (engine dormant). Like pop+burst
animation added (pure geometry in SonoraLogic, unit-tested). Playback/session
code, EQ3 screen and DSP untouched. Tests 130/130 (5 new). APK 13,411,339 bytes,
Drive file 1nDkcE5GCU_gRYO8G3bF4_kLDEM4A2vqZ (anyone-with-link verified).
