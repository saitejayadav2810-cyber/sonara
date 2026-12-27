package com.sonora.audio.player

import com.sonora.audio.data.DspLogic
import com.sonora.audio.data.EqPreset
import com.sonora.audio.data.ReplayGainInfo
import com.sonora.audio.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Audio output routes tracked by [AudioRouteMonitor] (Phase 6). */
object AudioRoutes {
    const val SPEAKER = "SPEAKER"
    const val WIRED_HEADSET = "WIRED_HEADSET"
    const val BLUETOOTH = "BLUETOOTH"
    const val USB_DAC = "USB_DAC"

    fun label(route: String): String = when (route) {
        WIRED_HEADSET -> "Wired"
        BLUETOOTH -> "Bluetooth"
        USB_DAC -> "USB DAC"
        else -> "Speaker"
    }
}

/**
 * Live DSP state shared between the UI, the playback service's audio
 * processor and the audiofx effects. The UI writes here (and persists
 * to SettingsStore); the audio thread only reads @Volatile fields, so
 * slider moves take effect without rebuilding the player.
 */
object DspRuntime {

    /**
     * v1.1.19: the Equalizer page's overall effects switch for the
     * CURRENT route (the header switch). Stored per route; Speaker
     * defaults OFF, other outputs default ON. When false, every
     * Equalizer-page layer is bypassed while its settings remain
     * saved. [eqEnabled] below is only the first card's 10-band EQ.
     */
    @Volatile var effectsEnabled: Boolean = false
    @Volatile var eqEnabled: Boolean = false
    @Volatile var bandGains: FloatArray = FloatArray(10)
    @Volatile var preampDb: Float = 0f
    @Volatile var autoPreamp: Boolean = true
    @Volatile var bassBoostPct: Int = 0
    @Volatile var virtualizerPct: Int = 0
    // v1.1.5 (EQ3 Cards): PCM stereo-stage state (crossfeed /
    // limiter / balance), read per buffer by SonoraAudioProcessor.
    @Volatile var crossfeedPct: Int = 0
    @Volatile var limiterEnabled: Boolean = false
    @Volatile var balance: Float = 0f
    @Volatile var replayGainMode: String = "off"
    @Volatile var replayGainPreampDb: Float = 0f

    // v1.1.18: Adaptive Hearing + Tone live state. The hearing
    // layer is independent of the first card's 10-band EQ switch
    // (like Samsung's Adapt Sound vs its equalizer), but v1.1.19
    // places it under the page-wide overall effects gate as well:
    // audible only when effectsEnabled + hearingEnabled allow it
    // and bit-perfect bypass is not engaged. Band arrays are the
    // final per-ear corrections consumed verbatim by the processor.
    @Volatile var hearingEnabled: Boolean = false
    @Volatile var hearingSource: String = ""
    @Volatile var hearingLeftBands: FloatArray = FloatArray(10)
    @Volatile var hearingRightBands: FloatArray = FloatArray(10)
    @Volatile var hearingLeftLifts: FloatArray = FloatArray(7)
    @Volatile var hearingRightLifts: FloatArray = FloatArray(7)
    @Volatile var hearingClearSoft: String = DspLogic.CLEAR_SOFT_NONE
    /** The last test result's own slot (survives age-preset selection). */
    @Volatile var hearingTestLeftLifts: FloatArray = FloatArray(7)
    @Volatile var hearingTestRightLifts: FloatArray = FloatArray(7)
    @Volatile var hearingTestTakenMs: Long = 0L
    @Volatile var toneBassTreble: Int = 0
    @Volatile var toneInstrumentVocal: Int = 0

    /** True when a hearing TEST has ever been completed on this route. */
    val hasTestProfile: Boolean get() = hearingTestTakenMs > 0L

    /**
     * Applies a profile (test result or age preset): derives the
     * per-ear band gains from the lifts + Clear/Soft, enables the
     * layer, persists. A test result also lands in the test slot.
     */
    fun applyHearingProfile(
        settings: SettingsStore,
        source: String,
        leftLifts: FloatArray,
        rightLifts: FloatArray,
        isTestResult: Boolean,
    ) {
        hearingSource = source
        hearingLeftLifts = FloatArray(7) { i -> leftLifts.getOrElse(i) { 0f } }
        hearingRightLifts = FloatArray(7) { i -> rightLifts.getOrElse(i) { 0f } }
        hearingLeftBands = DspLogic.hearingProfileBandGains(hearingLeftLifts, hearingClearSoft)
        hearingRightBands = DspLogic.hearingProfileBandGains(hearingRightLifts, hearingClearSoft)
        hearingEnabled = true
        if (isTestResult) {
            hearingTestLeftLifts = hearingLeftLifts.copyOf()
            hearingTestRightLifts = hearingRightLifts.copyOf()
            hearingTestTakenMs = System.currentTimeMillis()
        }
        persist(settings)
    }

    /** Clear/Soft change: re-derive the bands from the active lifts. */
    fun setHearingClearSoft(settings: SettingsStore, mode: String) {
        hearingClearSoft = mode
        hearingLeftBands = DspLogic.hearingProfileBandGains(hearingLeftLifts, mode)
        hearingRightBands = DspLogic.hearingProfileBandGains(hearingRightLifts, mode)
        persist(settings)
    }

    /** True when a hearing profile exists (test or age preset) to apply. */
    val hasHearingProfile: Boolean get() = hearingSource.isNotEmpty()

    /**
     * Per-channel hearing gains for the processor: the profile's
     * bands when enabled and not bypassed, exact zeros otherwise
     * (the layer is then a true bypass). [channel] 0 = left,
     * 1 = right; higher channels reuse the right ear, matching how
     * the stereo stage treats extra channels.
     */
    fun hearingGains(channel: Int): FloatArray =
        if (DspLogic.hearingLayerActive(effectsEnabled, hearingEnabled, hasHearingProfile, dspBypassed)) {
            (if (channel == 0) hearingLeftBands else hearingRightBands).copyOf()
        } else {
            FloatArray(10)
        }

    /** True when the first card's 10-band EQ is actually audible. */
    val equalizerCardActive: Boolean
        get() = DspLogic.equalizerCardActive(effectsEnabled, eqEnabled, dspBypassed)

    /** True when either Tone dial is off centre and the overall gate allows it. */
    val toneActive: Boolean
        get() = DspLogic.toneLayerActive(
            effectsEnabled, dspBypassed, toneBassTreble, toneInstrumentVocal,
        )

    /** Balance/limiter after the overall + bit-perfect gates. */
    fun stageSettings(): Pair<Float, Boolean> =
        DspLogic.effectiveStageSettings(effectsEnabled, dspBypassed, balance, limiterEnabled)

    /** ReplayGain tags of the currently playing local track (null = none / remote). */
    @Volatile var currentReplayGain: ReplayGainInfo? = null

    /** Bumped on every DSP-relevant change so the service can re-apply audiofx strengths. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    private val _route = MutableStateFlow(AudioRoutes.SPEAKER)
    val route: StateFlow<String> = _route

    private val _bitPerfectActive = MutableStateFlow(false)
    val bitPerfectActive: StateFlow<Boolean> = _bitPerfectActive

    /** True when the DSP chain must be bypassed (bit-perfect mode engaged). */
    val dspBypassed: Boolean get() = _bitPerfectActive.value

    fun setRoute(route: String) { _route.value = route }
    fun setBitPerfectActive(active: Boolean) { _bitPerfectActive.value = active }

    fun bump() { synchronized(this) { _revision.value += 1 } }

    /** Loads persisted EQ state (called once at app start). */
    fun loadFrom(settings: SettingsStore) {
        // v1.1.18 one-time migration: the Bass & Stage card is gone
        // (user order), so its three controls — Bass boost,
        // Virtualizer, Crossfeed — are zeroed wherever they were
        // persisted, once, and can never reappear as invisible
        // active effects. Their runtime fields stay (presets and
        // backups still carry the values) but are pinned at 0 from
        // here on: loadFrom ignores the stored values below.
        if (!settings.bassStageMigratedV1118) {
            settings.eqBassBoost = 0
            settings.eqVirtualizer = 0
            settings.eqCrossfeed = 0
            settings.bassStageMigratedV1118 = true
            com.sonora.audio.data.DiagLog.log(
                "eq", "bass & stage removed in v1.1.18: controls zeroed",
            )
        }
        eqEnabled = settings.eqEnabled
        loadEffectsFrom(settings, _route.value)
        bandGains = settings.eqBands()
        preampDb = settings.eqPreampDb
        autoPreamp = settings.eqAutoPreamp
        bassBoostPct = 0 // v1.1.18: removed control — pinned neutral (see migration above)
        virtualizerPct = 0 // v1.1.18: removed control — pinned neutral
        crossfeedPct = 0 // v1.1.18: removed control — pinned neutral
        limiterEnabled = settings.eqLimiter
        balance = settings.eqBalance
        replayGainMode = settings.replayGainMode
        replayGainPreampDb = settings.replayGainPreampDb
        loadHearingFrom(settings, _route.value)
    }

    /** Loads the overall effects switch stored for [route]. */
    fun loadEffectsFrom(settings: SettingsStore, route: String) {
        effectsEnabled = settings.effectsEnabled(route)
    }

    /** Loads the hearing profile + Tone dials stored for [route]. */
    fun loadHearingFrom(settings: SettingsStore, route: String) {
        val s = settings.hearingState(route)
        hearingEnabled = s.enabled
        hearingSource = s.source
        hearingLeftBands = FloatArray(10) { i -> s.leftBands.getOrElse(i) { 0f } }
        hearingRightBands = FloatArray(10) { i -> s.rightBands.getOrElse(i) { 0f } }
        hearingLeftLifts = FloatArray(7) { i -> s.leftLifts.getOrElse(i) { 0f } }
        hearingRightLifts = FloatArray(7) { i -> s.rightLifts.getOrElse(i) { 0f } }
        hearingClearSoft = s.clearSoft
        hearingTestLeftLifts = FloatArray(7) { i -> s.testLeftLifts.getOrElse(i) { 0f } }
        hearingTestRightLifts = FloatArray(7) { i -> s.testRightLifts.getOrElse(i) { 0f } }
        hearingTestTakenMs = s.testTakenMs
        toneBassTreble = s.toneBassTreble
        toneInstrumentVocal = s.toneInstrumentVocal
    }

    /** The live hearing + Tone state as one storable value. */
    fun hearingState(): com.sonora.audio.data.HearingProfileState =
        com.sonora.audio.data.HearingProfileState(
            enabled = hearingEnabled,
            source = hearingSource,
            leftBands = hearingLeftBands.toList(),
            rightBands = hearingRightBands.toList(),
            leftLifts = hearingLeftLifts.toList(),
            rightLifts = hearingRightLifts.toList(),
            clearSoft = hearingClearSoft,
            testLeftLifts = hearingTestLeftLifts.toList(),
            testRightLifts = hearingTestRightLifts.toList(),
            testTakenMs = hearingTestTakenMs,
            toneBassTreble = toneBassTreble,
            toneInstrumentVocal = toneInstrumentVocal,
        )

    /** Applies a preset to the live state and persists it as the current EQ. */
    fun applyPreset(preset: EqPreset, settings: SettingsStore) {
        // State comes from the one pure mapping (unit-tested): a
        // preset — Flat included — sets bands, preamp, bass boost
        // and virtualizer together, so no stale value survives it.
        val state = DspLogic.presetState(preset)
        bandGains = state.bandGainsDb
        preampDb = state.preampDb
        bassBoostPct = state.bassBoost
        virtualizerPct = state.virtualizer
        settings.setEqBands(bandGains)
        settings.eqPreampDb = state.preampDb
        settings.eqBassBoost = state.bassBoost
        settings.eqVirtualizer = state.virtualizer
        settings.eqPresetName = preset.name
        bump()
    }

    /** Persists the live state after slider edits. */
    fun persist(settings: SettingsStore) {
        settings.eqEnabled = eqEnabled
        settings.setEffectsEnabled(_route.value, effectsEnabled)
        settings.setEqBands(bandGains)
        settings.eqPreampDb = preampDb
        settings.eqAutoPreamp = autoPreamp
        settings.eqBassBoost = bassBoostPct
        settings.eqVirtualizer = virtualizerPct
        settings.eqCrossfeed = crossfeedPct
        settings.eqLimiter = limiterEnabled
        settings.eqBalance = balance
        settings.replayGainMode = replayGainMode
        settings.replayGainPreampDb = replayGainPreampDb
        // v1.1.18: hearing + Tone persist under the CURRENT route.
        settings.saveHearingState(_route.value, hearingState())
        bump()
    }

    /** Total input gain (dB) the processor should apply right now. */
    fun totalGainDb(): Double {
        if (dspBypassed) return 0.0
        val eqActive = equalizerCardActive
        // ReplayGain lives in Settings → Playback & Audio, not on
        // the Equalizer page, so the overall Equalizer gate does
        // not switch it off; only the EQ preamp/bands are gated.
        val rgInfo = if (replayGainMode != "off") currentReplayGain else null
        return DspLogic.totalGainDb(
            preampDb = if (eqActive) preampDb else 0f,
            autoPreamp = autoPreamp,
            gainsDb = if (eqActive) bandGains else FloatArray(10),
            mode = replayGainMode,
            info = rgInfo,
            rgPreampDb = replayGainPreampDb,
        )
    }

    /** Band gains the processor should use right now (flat when gated off or bypassed). */
    fun activeGains(): FloatArray =
        if (equalizerCardActive) bandGains.copyOf() else FloatArray(10)
}
