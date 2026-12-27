package com.sonora.audio.player

import android.media.MediaPlayer
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DspLogic
import java.io.File

/**
 * v1.1.18: plays the Adaptive Hearing test beeps.
 *
 * Mechanism (chosen deliberately, documented in AUDIT_v1118): the
 * beeps are generated as stereo WAV bytes by the pure
 * [DspLogic.hearingToneWavBytes] (one channel driven, the other
 * digital silence; stepped levels; peak hard-capped) and played
 * through a DEDICATED [MediaPlayer] — NOT through the playback
 * service's ExoPlayer. Two reasons:
 *  1. The test must never hijack the user's queue: the session
 *     player keeps its queue and state untouched while beeps play.
 *  2. The beeps must be RAW: ExoPlayer's sink carries the app's
 *     whole DSP chain (EQ, the hearing layer itself), so a beep
 *     routed there would measure the chain's settings, not the
 *     user's ears. A plain MediaPlayer reaches the output through
 *     the system mixer only.
 *
 * One beep at a time; [play] replaces any beep still sounding.
 */
class HearingTonePlayer(private val cacheDir: File) {

    private var player: MediaPlayer? = null
    private val beepFile = File(cacheDir, "hearing_beep.wav")

    /** Plays one beep; [onDone] fires on completion or failure. */
    fun play(freqHz: Int, ear: Int, levelDb: Float, onDone: () -> Unit) {
        stop()
        try {
            beepFile.writeBytes(DspLogic.hearingToneWavBytes(freqHz, ear, levelDb))
            val mp = MediaPlayer()
            player = mp
            mp.setDataSource(beepFile.absolutePath)
            mp.setOnCompletionListener {
                if (player === it) player = null
                runCatching { it.release() }
                onDone()
            }
            mp.setOnErrorListener { p, _, _ ->
                if (player === p) player = null
                runCatching { p.release() }
                onDone()
                true
            }
            mp.prepare()
            mp.start()
        } catch (t: Throwable) {
            stop()
            DiagLog.log(
                "hearing",
                "beep failed (${freqHz}Hz ear=$ear level=$levelDb): " +
                    "${t.javaClass.simpleName}: ${t.message}",
            )
            onDone()
        }
    }

    fun stop() {
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
    }
}
