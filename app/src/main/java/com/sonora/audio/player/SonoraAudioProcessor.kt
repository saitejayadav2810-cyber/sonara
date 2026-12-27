package com.sonora.audio.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DspLogic
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * The Phase 6 DSP processor in ExoPlayer's audio sink chain:
 * per-channel 10-band RBJ biquad cascade + gain staging (EQ preamp /
 * auto-preamp / ReplayGain, peak-limited) + threshold soft clipping.
 *
 * v1.1.5 (EQ3 Cards): a stereo stage runs AFTER the per-channel EQ —
 * L/R balance → −1 dBFS peak limiter ([DspLogic.StereoStage]). Each
 * stage is an exact identity at its neutral setting, and bit-perfect
 * mode neutralises the whole stage. (The crossfeed that sat between
 * them was removed in v1.1.18 with the Bass & Stage card.)
 *
 * v1.1.18: two layers run BEFORE the 10-band cascade, in this order:
 *  1. the Adaptive Hearing layer — a SEPARATE per-channel biquad
 *     cascade carrying each ear's own correction gains (the stereo-
 *     linked EQ cascade is untouched by it), no gain staging, no
 *     soft clip (peak protection stays with the main chain);
 *  2. the Tone stage — Samsung-style Bass–Treble tilt shelves +
 *     Instrument–Vocal presence bell, stereo-linked.
 * Chain order: hearing → tone → 10-band EQ → stereo stage.
 *
 * Transparency guarantee: when the overall Equalizer gate is off
 * (or the 10-band card is off), ReplayGain is off (or the current
 * track has no tags), the stereo stage is neutral, the hearing
 * layer is off/flat, the Tone dials are centred and bit-perfect is
 * not adding gain, the processor copies bytes through untouched —
 * no filtering, no clipping. When ONLY the stereo stage
 * is active, the EQ cascade is skipped entirely (its soft clipper
 * must not pre-round peaks the limiter is responsible for).
 * Settings are read from [DspRuntime] per buffer, so UI changes
 * apply live without rebuilding the player.
 */
class SonoraAudioProcessor : BaseAudioProcessor() {

    private var sampleRate = -1
    private var channelCount = -1
    private var encoding = C.ENCODING_PCM_16BIT
    private var chains: Array<DspLogic.EqChain> = emptyArray()
    private var hearingChains: Array<DspLogic.EqChain> = emptyArray()
    private var toneStages: Array<DspLogic.ToneStage> = emptyArray()
    private val stereoStage = DspLogic.StereoStage()
    private var eqActive = false
    private var hearingActive = false
    private var toneActive = false
    private var lastConfigKey: String = ""

    // v1.1.6 forensic bisect: exception traps. The FIRST exception
    // per method is DiagLogged with a [dsp] tag + the first stack
    // lines, then RETHROWN — behaviour in the non-crashing case is
    // byte-identical; nothing is ever swallowed here.
    private val trappedMethods = mutableSetOf<String>()

    private inline fun <T> trap(method: String, block: () -> T): T {
        try {
            return block()
        } catch (t: Throwable) {
            if (trappedMethods.add(method)) {
                DiagLog.log(
                    "dsp",
                    "EXCEPTION in $method: ${t.javaClass.name}: ${t.message}\n" +
                        t.stackTraceToString().lines().take(6).joinToString("\n"),
                )
            }
            throw t
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        trap("configure") {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
                inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
            ) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            sampleRate = inputAudioFormat.sampleRate
            channelCount = inputAudioFormat.channelCount
            encoding = inputAudioFormat.encoding
            chains = Array(channelCount.coerceAtLeast(1)) { DspLogic.EqChain() }
            hearingChains = Array(channelCount.coerceAtLeast(1)) { DspLogic.EqChain() }
            toneStages = Array(channelCount.coerceAtLeast(1)) { DspLogic.ToneStage() }
            lastConfigKey = ""
            // v1.1.6: one configure line per track so the log shows
            // exactly what the sink asked this processor to run.
            DiagLog.log(
                "dsp",
                "configure in=${inputAudioFormat.sampleRate}Hz/" +
                    "${inputAudioFormat.channelCount}ch/enc=${inputAudioFormat.encoding} " +
                    "out=${inputAudioFormat.sampleRate}Hz/" +
                    "${inputAudioFormat.channelCount}ch/enc=${inputAudioFormat.encoding} " +
                    "active=${isActive}",
            )
            inputAudioFormat
        }

    /** Effective stereo-stage settings — neutral when overall effects are off or bit-perfect bypasses DSP. */
    private fun stageSettings(): Pair<Float, Boolean> = DspRuntime.stageSettings()

    private fun stageNeutral(): Boolean {
        val (bal, lim) = stageSettings()
        return bal == 0f && !lim
    }

    /** Rebuilds filter/stage configuration only when the effective DSP state actually changed. */
    private fun syncChainConfig() {
        val gains = DspRuntime.activeGains()
        val totalDb = DspRuntime.totalGainDb()
        val (bal, lim) = stageSettings()
        // v1.1.18 layers. Hearing gains are per channel; a mono
        // stream gets the two ears' average (per-ear correction is
        // meaningless on a single channel — documented in the audit).
        val hearL = DspRuntime.hearingGains(0)
        val hearR = DspRuntime.hearingGains(1)
        val tiltDb = if (DspRuntime.toneActive) {
            DspLogic.toneTiltDb(DspRuntime.toneBassTreble)
        } else 0f
        val bellDb = if (DspRuntime.toneActive) {
            DspLogic.vocalBellDb(DspRuntime.toneInstrumentVocal)
        } else 0f
        val key = "$sampleRate|$channelCount|" + gains.joinToString(",") + "|" +
            (totalDb * 100).roundToInt() + "|" + DspRuntime.dspBypassed + "|" +
            (bal * 100).roundToInt() + "|" + lim + "|" +
            hearL.joinToString(",") + "|" + hearR.joinToString(",") + "|" +
            (tiltDb * 100).roundToInt() + "|" + (bellDb * 100).roundToInt()
        if (key == lastConfigKey) return
        lastConfigKey = key
        eqActive = !isTransparent(gains, totalDb)
        val totalLinearDb = if (eqActive) totalDb else 0.0
        chains.forEach { it.configure(sampleRate, gains, totalLinearDb) }
        hearingActive = hearL.any { it != 0f } || hearR.any { it != 0f }
        hearingChains.forEachIndexed { ch, chain ->
            val g = when {
                channelCount <= 1 -> FloatArray(10) { i -> (hearL[i] + hearR[i]) / 2f }
                ch == 0 -> hearL
                else -> hearR
            }
            chain.configure(sampleRate, g, 0.0)
        }
        toneActive = tiltDb != 0f || bellDb != 0f
        toneStages.forEach { it.configure(sampleRate, tiltDb, bellDb) }
        stereoStage.configure(sampleRate, bal, lim)
    }

    private fun isTransparent(gains: FloatArray, totalDb: Double): Boolean =
        gains.all { it == 0f } && kotlin.math.abs(totalDb) < 0.001

    /** One frame through hearing → tone → EQ (each when active), then the stereo stage. */
    private fun processFrame(frame: DoubleArray): DoubleArray {
        var out = frame
        if (hearingActive) {
            out = DoubleArray(out.size) { hearingChains[it].processNoClip(out[it]) }
        }
        if (toneActive) {
            out = DoubleArray(out.size) { toneStages[it].process(out[it]) }
        }
        val eq = if (eqActive) {
            DoubleArray(out.size) { chains[it].process(out[it]) }
        } else {
            out
        }
        return when {
            eq.size == 1 -> doubleArrayOf(stereoStage.processMono(eq[0]))
            eq.size >= 2 -> {
                val (l, r) = stereoStage.processFrame(eq[0], eq[1])
                eq[0] = l
                eq[1] = r
                // Extra channels (rare in music): limiter only.
                for (i in 2 until eq.size) eq[i] = stereoStage.processMono(eq[i])
                eq
            }
            else -> eq
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        trap("queueInput") { queueInputTrapped(inputBuffer) }
    }

    private fun queueInputTrapped(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val gains = DspRuntime.activeGains()
        val totalDb = DspRuntime.totalGainDb()
        val outputBuffer = replaceOutputBuffer(size)
        // v1.1.18: the fast path must also see the hearing + Tone
        // layers — either one active means real processing.
        val layersOff = !DspRuntime.toneActive &&
            DspRuntime.hearingGains(0).all { it == 0f } &&
            DspRuntime.hearingGains(1).all { it == 0f }
        if ((isTransparent(gains, totalDb) && stageNeutral() && layersOff) ||
            sampleRate <= 0 || chains.isEmpty()
        ) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }
        syncChainConfig()
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        outputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val chCount = channelCount.coerceAtLeast(1)
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = size / 2 / chCount
                repeat(frames) {
                    val frame = DoubleArray(chCount) { inputBuffer.short.toDouble() / 32768.0 }
                    for (v in processFrame(frame)) {
                        outputBuffer.putShort(
                            (v.coerceIn(-1.0, 1.0) * 32768.0).roundToInt()
                                .coerceIn(-32768, 32767).toShort(),
                        )
                    }
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frames = size / 4 / chCount
                repeat(frames) {
                    val frame = DoubleArray(chCount) { inputBuffer.float.toDouble() }
                    for (v in processFrame(frame)) {
                        outputBuffer.putFloat(v.coerceIn(-1.0, 1.0).toFloat())
                    }
                }
            }
            else -> outputBuffer.put(inputBuffer)
        }
        // Consume any remainder (misaligned tail) untouched.
        if (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    // v1.1.6: BaseAudioProcessor.configure/queueEndOfStream/flush/
    // reset are final — their hooks (onConfigure/onQueueEndOfStream/
    // onFlush/onReset above and below) are trapped instead, and the
    // two non-final surface methods are trapped by overriding them.
    override fun onQueueEndOfStream() {
        trap("queueEndOfStream") { super.onQueueEndOfStream() }
    }

    override fun getOutput(): ByteBuffer = trap("getOutput") { super.getOutput() }

    override fun isEnded(): Boolean = trap("isEnded") { super.isEnded() }

    override fun onFlush() {
        trap("flush") {
            chains.forEach { it.reset() }
            hearingChains.forEach { it.reset() }
            toneStages.forEach { it.reset() }
            stereoStage.reset()
        }
    }

    override fun onReset() {
        trap("reset") {
            chains = emptyArray()
            hearingChains = emptyArray()
            toneStages = emptyArray()
            lastConfigKey = ""
            sampleRate = -1
            channelCount = -1
        }
    }
}
