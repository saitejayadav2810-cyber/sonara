# Sonora v1.1.30 audit — Sound Tuner EQ overhaul

Base: v1.1.29 (`52e098f`). User report (5 Dec 2026):
equalizer change is not felt after previous updates;
replace the first equalizer with the best tuners from
dedicated music players and fix every EQ sub-option.

## Root cause

The EQ chain itself was sound, but three gates made edits
inaudible: the Speaker route defaults overall effects OFF
(v1.1.19 rule), the first card had its own separate switch,
and Flat bands change nothing. Reset all also silently
disabled the limiter, and the Protection headroom readout
ignored auto-preamp.

## Fix

- First card is now Sound Tuner: dedicated-player style
  profiles (Flat, Smooth, Warm, Vocal, Bright, Bass,
  Detailed), an Intensity control, and Bass/Mid/Treble
  musical controls building one smooth curve
  (`DspLogic.tunerCurve`). Fine 10-band sliders remain.
- Turning the tuner on, picking a profile or preset, or
  importing AutoEq now also enables the overall effects
  gate for the current route, so edits are audible.
- Protection headroom now includes auto-preamp.
- Reset all restores limiter and auto-preamp ON and
  centres Tone and tuner controls.
- Tuner settings persist (profile, intensity, tilt).

## Gates

- Tests: 219/219 green (3 new tuner-curve tests).
- APK: `Sonora-v1.1.30.apk`, **14,145,366 bytes**, SHA-256 `ceac41e3c97375f9d160007fe4248941a0325a8770cc3615ac84b2864936a16c`.
- Dex proof: `playerCommands=` tripwire present; "Sound Tuner" present.
- Not device-tested. Phone check: open Equalizer, pick
  Bass or Vocal profile, confirm sound change is clear;
  move Intensity and Bass/Mid/Treble and hear smooth change.
