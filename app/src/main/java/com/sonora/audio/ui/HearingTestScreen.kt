package com.sonora.audio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DspLogic
import com.sonora.audio.player.DspRuntime
import com.sonora.audio.player.HearingTonePlayer

/**
 * v1.1.18: the Adaptive Hearing test — Samsung Adapt Sound's flow,
 * mirrored: DISCRETE BEEPS, one ear at a time (left fully, then
 * right), one frequency at a time; each frequency's beeps ascend
 * from below audibility in 5 dB steps, and the user answers per
 * beep — "I hear it" records that frequency's threshold, "Can't
 * hear it" moves to the next louder beep; a frequency never heard
 * at the loudest beep takes the maximum threshold (and so the
 * largest lift). Progress runs to 100% across all 14 ear/frequency
 * pairs, and the per-ear curve builds LIVE on screen as answers
 * accumulate.
 *
 * Beeps play through [HearingTonePlayer] (a dedicated MediaPlayer)
 * — never through the playback queue, and never through the DSP
 * chain the test is meant to measure around. During the test,
 * DspRuntime is untouched; only the DONE screen's Preview touches
 * it (temporarily, unpersisted), and Discard restores the stored
 * state wholesale via loadHearingFrom.
 *
 * Deliberate deviation from Samsung: no "preferred ear for phone
 * calls" step at the end — Sonora is media-only.
 */
@Composable
fun HearingTestScreen(ui: SonoraUi, onBack: () -> Unit) {
    val settings = ui.settings
    val context = LocalContext.current
    val tonePlayer = remember { HearingTonePlayer(context.cacheDir) }
    DisposableEffect(Unit) { onDispose { tonePlayer.stop() } }

    var phase by remember { mutableStateOf("intro") } // intro | testing | done
    var ear by remember { mutableStateOf(0) } // 0 = left, 1 = right
    var freqIdx by remember { mutableStateOf(0) }
    var stepIdx by remember { mutableStateOf(0) }
    var beepPlaying by remember { mutableStateOf(false) }
    var beepNonce by remember { mutableStateOf(0) }
    // The DONE screen's Preview A/B as local state (mirrors
    // DspRuntime.hearingEnabled, which is not Compose-observable).
    var previewOn by remember { mutableStateOf(true) }
    // Threshold per ear per frequency; NaN = not measured yet.
    val thresholds = remember {
        Array(2) { FloatArray(DspLogic.HEARING_TEST_FREQS.size) { Float.NaN } }
    }

    val totalPairs = 2 * DspLogic.HEARING_TEST_FREQS.size
    val completedPairs = (0 until 2).sumOf { e ->
        thresholds[e].count { !it.isNaN() }
    }
    val progressPct = completedPairs * 100 / totalPairs

    fun playCurrentBeep() {
        beepPlaying = true
        tonePlayer.play(
            DspLogic.HEARING_TEST_FREQS[freqIdx], ear,
            DspLogic.HEARING_STEP_LEVELS_DB[stepIdx],
        ) { beepPlaying = false }
    }

    // A new (ear, frequency, step) presents its beep automatically.
    LaunchedEffect(phase, ear, freqIdx, stepIdx, beepNonce) {
        if (phase == "testing") playCurrentBeep()
    }

    fun advance() {
        stepIdx = 0
        when {
            freqIdx < DspLogic.HEARING_TEST_FREQS.size - 1 -> freqIdx++
            ear == 0 -> {
                ear = 1
                freqIdx = 0
            }
            else -> {
                // Test complete: enter the result with the profile
                // live in Personalized preview (unpersisted).
                val leftLifts = DspLogic.hearingLifts(thresholds[0])
                val rightLifts = DspLogic.hearingLifts(thresholds[1])
                DspRuntime.hearingSource = DspLogic.HEARING_SOURCE_TEST
                DspRuntime.hearingLeftLifts = leftLifts
                DspRuntime.hearingRightLifts = rightLifts
                DspRuntime.hearingLeftBands =
                    DspLogic.hearingProfileBandGains(leftLifts, DspRuntime.hearingClearSoft)
                DspRuntime.hearingRightBands =
                    DspLogic.hearingProfileBandGains(rightLifts, DspRuntime.hearingClearSoft)
                DspRuntime.hearingEnabled = true
                DspRuntime.bump()
                previewOn = true
                phase = "done"
                DiagLog.log(
                    "hearing",
                    "test complete: L=${leftLifts.joinToString()} R=${rightLifts.joinToString()}",
                )
            }
        }
    }

    fun discardAndBack() {
        tonePlayer.stop()
        if (phase == "done") {
            // The preview touched runtime state only; the stored
            // profile is restored wholesale.
            DspRuntime.loadHearingFrom(settings, DspRuntime.route.value)
            DspRuntime.bump()
        }
        onBack()
    }

    androidx.activity.compose.BackHandler(enabled = true) { discardAndBack() }

    Column(
        Modifier.fillMaxSize()
            .background(So.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { discardAndBack() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = So.Text)
            }
            Text(
                "Hearing Test", color = So.Text, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f),
            )
            if (phase == "testing") {
                Text(
                    "$progressPct%", color = So.Accent,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        when (phase) {
            "intro" -> {
                Text(
                    "Sound shaped to your ears", color = So.Text,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Put your headphones on and sit somewhere quiet. " +
                        "Set the volume to about half.",
                    color = So.Text, style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "You will hear short beeps — first in your LEFT ear only, " +
                        "then your RIGHT. Each beep series starts too quiet to " +
                        "hear and gets louder step by step. Tap “I hear it” the " +
                        "moment you can hear a beep; tap “Can't hear it” if you " +
                        "can't, and the next beep will be louder.",
                    color = So.Text, style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "This is a listening comfort test, not a medical test — " +
                        "it measures your hearing relative to itself so the " +
                        "music can be shaped to it.",
                    color = So.Muted, style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { phase = "testing" },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = So.Accent, contentColor = So.OnAccent,
                    ),
                ) {
                    Text("Begin Test", fontWeight = FontWeight.Bold)
                }
            }

            "testing" -> {
                LinearProgressIndicator(
                    progress = { progressPct / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = So.Accent, trackColor = So.Elevated,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "${if (ear == 0) "Left" else "Right"} ear · " +
                        "${completedPairs + 1} of $totalPairs",
                    color = So.Muted, style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    hearingFreqLabel(DspLogic.HEARING_TEST_FREQS[freqIdx]),
                    color = So.Text, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(12.dp))
                // Live per-ear curves from the answers so far.
                val displayLeft = displayBands(thresholds[0], DspRuntime.hearingClearSoft)
                val displayRight = displayBands(thresholds[1], DspRuntime.hearingClearSoft)
                HearingCurve(
                    leftGains = displayLeft, rightGains = displayRight,
                    hasProfile = completedPairs > 0,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("— Left ear", color = So.Accent, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.size(12.dp))
                    Text("— Right ear", color = So.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(20.dp))
                // Beep indicator: filled while a beep sounds.
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(72.dp)
                            .clip(CircleShape)
                            .background(if (beepPlaying) So.Accent else So.Elevated)
                            .border(1.dp, So.Border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (beepPlaying) "♪" else "·",
                            color = if (beepPlaying) So.OnAccent else So.Muted,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { beepNonce++ },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Replay beep", color = So.Accent) }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            tonePlayer.stop()
                            beepPlaying = false
                            if (stepIdx < DspLogic.HEARING_STEP_LEVELS_DB.size - 1) {
                                stepIdx++
                            } else {
                                // Loudest beep still not heard: the
                                // maximum threshold (largest lift).
                                thresholds[ear][freqIdx] =
                                    DspLogic.HEARING_STEP_LEVELS_DB.last()
                                advance()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Can't hear it", color = So.Text) }
                    Button(
                        onClick = {
                            tonePlayer.stop()
                            beepPlaying = false
                            thresholds[ear][freqIdx] =
                                DspLogic.HEARING_STEP_LEVELS_DB[stepIdx]
                            advance()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = So.Accent, contentColor = So.OnAccent,
                        ),
                    ) { Text("I hear it", fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { discardAndBack() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Cancel test", color = So.Error) }
            }

            else -> { // done
                Text(
                    "Your profile is ready", color = So.Text,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(8.dp))
                HearingCurve(
                    leftGains = DspRuntime.hearingLeftBands,
                    rightGains = DspRuntime.hearingRightBands,
                    hasProfile = true,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("— Left ear", color = So.Accent, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.size(12.dp))
                    Text("— Right ear", color = So.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Preview", color = So.Text,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Compare against the song playing now — the switch is live.",
                    color = So.Muted, style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = previewOn,
                        onClick = {
                            previewOn = true
                            DspRuntime.hearingEnabled = true
                            DspRuntime.bump()
                        },
                        label = { Text("Personalized") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                    FilterChip(
                        selected = !previewOn,
                        onClick = {
                            previewOn = false
                            DspRuntime.hearingEnabled = false
                            DspRuntime.bump()
                        },
                        label = { Text("Original") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        DspRuntime.applyHearingProfile(
                            settings, DspLogic.HEARING_SOURCE_TEST,
                            DspLogic.hearingLifts(thresholds[0]),
                            DspLogic.hearingLifts(thresholds[1]),
                            isTestResult = true,
                        )
                        DiagLog.log("hearing", "test profile saved")
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = So.Accent, contentColor = So.OnAccent,
                    ),
                ) { Text("Save Profile", fontWeight = FontWeight.Bold) }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        onClick = {
                            thresholds.forEach { it.fill(Float.NaN) }
                            ear = 0
                            freqIdx = 0
                            stepIdx = 0
                            phase = "testing"
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Retake", color = So.Accent) }
                    TextButton(
                        onClick = { discardAndBack() },
                        modifier = Modifier.weight(1f),
                    ) { Text("Discard", color = So.Error) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Display bands for a partially-answered ear: unmeasured
 * frequencies borrow the best measured threshold (lift 0) so the
 * live curve only shows what the answers have actually earned.
 */
private fun displayBands(thresholds: FloatArray, clearSoft: String): FloatArray {
    val measured = thresholds.filter { !it.isNaN() }
    if (measured.isEmpty()) return FloatArray(10)
    val best = measured.min()
    val filled = FloatArray(thresholds.size) { i ->
        if (thresholds[i].isNaN()) best else thresholds[i]
    }
    return DspLogic.hearingProfileBandGains(DspLogic.hearingLifts(filled), clearSoft)
}

private fun hearingFreqLabel(freqHz: Int): String =
    if (freqHz >= 1000) "${freqHz / 1000} kHz" else "$freqHz Hz"
