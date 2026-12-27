# Sonora v1.1.19 audit — route-aware overall Equalizer gate

Date: 25 Nov 2026
Base: v1.1.18 (`d5dfece`)
Version: 1.1.19, versionCode 21

## User order

From the Equalizer screenshot (Speaker route): playing on the phone speaker should have no equalizer effects. Add an overall button, default OFF for Speaker, so all Equalizer effects stay off there; on any other output the equalizer should be on and effective. Make the top button the overall equalizer button, and add one button inside the first Equalizer card for that card.

## Implementation

- The header switch is now the **overall effects** gate for the current output route (`DspRuntime.effectsEnabled`).
- The overall gate is stored per route in `SettingsStore` (`eq_effects_enabled_<route>`). Absent storage uses the route default: `SPEAKER` = OFF; `WIRED_HEADSET`, `BLUETOOTH`, `USB_DAC` = ON. A stored user choice wins over the default in both directions.
- The first Equalizer card now carries its own switch in its header. That switch is the legacy `eq_enabled` state, so upgrades keep the existing first-card state while the new overall gate starts from the route defaults.
- The 10-band card is audible only when overall effects are ON, the card switch is ON, and bit-perfect DSP bypass is not engaged.
- When overall effects are OFF, the DSP chain bypasses every Equalizer-page layer: 10-band EQ/preamp, Adaptive Hearing, Tone, limiter and L/R balance. Settings remain saved; only audibility is gated.
- ReplayGain is intentionally not gated by the Equalizer overall switch because it lives in Settings → Playback & Audio, not on the Equalizer page. Bit-perfect mode still bypasses DSP as before.
- Route changes load the new route's overall state and log `Overall equalizer effects for <route>: <true|false>` in Diagnostics.
- The Equalizer page shows “All equalizer effects are off for <route>.” when the overall gate is off, and the Adaptive Hearing profile subtitle reads “Saved — overall effects off” instead of claiming the profile is applying.

## Tests

- Added pure gate tests in `SonoraLogicTest`:
  - Speaker defaults OFF; Wired/Bluetooth/USB DAC default ON; stored choices override defaults.
  - Overall OFF bypasses the 10-band card, Adaptive Hearing, Tone and the Protection/Output stage; bit-perfect bypass still wins.
- Unit tests: **203/203 green**.

## Gates

- Manual build: `VERSION_CODE=21 VERSION_NAME=1.1.19 ./manual-build/build-sonora.sh` — BUILD OK.
- APK: `Sonora-v1.1.19.apk`, **13,977,430 bytes**.
- `aapt2 dump badging`: `com.sonora.audio`, versionCode 21, versionName 1.1.19, minSdk 26, targetSdk 34.
- `apksigner verify`: same debug signer, SHA-256 `29650e041346e56ae75de4c4a35297c6a458b5ebfa37a8b72afa7f634addb154`.
- `zipalign -c -p 4`: OK.
- Dex/APK proof: zero `.so`; zero `onnx`; zero `Karaoke` class strings (only the required v1.1.17 leftover-cleanup path/log strings remain); `playerCommands=` tripwire present; `eq_effects_enabled_` key present; “JioSaavn” display strings remain confined to Settings → Online Sources (plus the brand-strip literal).
- PlaybackService diff vs v1.1.18: none. The v1.1.7 `DEFAULT_PLAYER_COMMANDS` onConnect fix is untouched.
- Drive: Sonora Project folder file `1P9n2dfKRNJVnhjc19knAcMGbjjsF1MQB`; Drive size matches local size; anyone-with-link reader permission verified (inherited from the folder).

## Phone checks

1. On Speaker, open Equalizer: top overall switch should be OFF and the page should say all equalizer effects are off for Speaker. Play a song: EQ bands, Adaptive Hearing, Tone, limiter and balance should not change the sound.
2. Connect headphones/Bluetooth: top overall switch should be ON by default. With the first-card switch ON, move a band or choose a preset and confirm the sound changes.
3. Turn the first-card switch OFF while overall is ON: bands/preamp should stop affecting sound, while Adaptive Hearing/Tone remain governed by their own controls.
4. Switch back to Speaker: overall should return to OFF unless it was manually turned ON for Speaker earlier.
