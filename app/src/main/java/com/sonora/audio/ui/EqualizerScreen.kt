package com.sonora.audio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DspLogic
import com.sonora.audio.data.EqPreset
import com.sonora.audio.player.AudioRoutes
import com.sonora.audio.player.DspRuntime
import kotlin.math.roundToInt

/**
 * Equalizer — v1.1.5 rebuild to the user-picked "EQ3 Cards" layout
 * on Sonora theme tokens. Every control writes [DspRuntime] live
 * and persists through the same SettingsStore keys as before; the
 * genuinely new features are the live response curve (drawn from
 * the real biquad coefficients), the −1 dBFS limiter, the computed
 * headroom readout and L/R balance — all real DSP in
 * [com.sonora.audio.player.SonoraAudioProcessor]'s stereo stage.
 *
 * v1.1.18: the Bass & Stage card is REMOVED (user order) — Bass
 * boost / Virtualizer / Crossfeed are gone from the page and zeroed
 * in the chain (see DspRuntime's migration). In their place, two
 * new cards sit directly under the Equalizer card: Adaptive
 * Hearing (Samsung Adapt Sound mirror: per-ear test, age presets,
 * Clear/Soft, Personalized/Original switch) and Tone (Samsung
 * SoundAlive's two balance dials: Bass–Treble tilt,
 * Instrument–Vocal bell).
 *
 * v1.1.19: the header switch is the page-wide overall effects
 * gate for the current output route (Speaker defaults OFF, other
 * outputs default ON). The first card carries its own switch for
 * the 10-band EQ only; the card is audible only when both allow it.
 *
 * Deliberately NOT built from the mock: its "Output level — live
 * peak meter". No real per-sample peak feed reaches the UI; the
 * Protection card shows the honestly COMPUTED headroom instead of a
 * fabricated meter.
 */
@Composable
fun EqualizerScreen(ui: SonoraUi, onBack: () -> Unit, onOpenHearingTest: () -> Unit) {
    val settings = ui.settings
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val route by DspRuntime.route.collectAsState()
    val bitPerfect by DspRuntime.bitPerfectActive.collectAsState()
    var saveName by remember { mutableStateOf("") }
    var importMsg by remember { mutableStateOf<String?>(null) }

    fun live() { DspRuntime.bump(); refresh++ }
    fun persist() { DspRuntime.persist(settings); refresh++ }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
            } catch (_: Throwable) { null }
            val profile = text?.let { DspLogic.parseAutoEq(it) }
            if (profile != null && profile.filtersParsed > 0) {
                DspRuntime.bandGains = profile.bandGainsDb
                DspRuntime.preampDb = profile.preampDb.toFloat().coerceIn(-12f, 12f)
                DspRuntime.eqEnabled = true
                // v1.1.30: an imported correction must be audible.
                DspRuntime.effectsEnabled = true
                settings.eqPresetName = "AutoEq import"
                persist()
                importMsg = "Imported ${profile.filtersParsed} filter(s), preamp ${profile.preampDb} dB"
                DiagLog.log("eq", importMsg!!)
            } else {
                importMsg = "No EQ filters found in that file"
            }
        }
    }

    val customPresets = remember(refresh) { ui.store.customEqPresets() }
    val allPresets = DspLogic.BUILT_IN_PRESETS + customPresets

    // Insets: since v1.1.10 this screen renders INSIDE the
    // MainActivity Scaffold (it no longer replaces it), and the
    // Scaffold's padding supplies both bar insets — the hand-added
    // statusBarsPadding from v1.1.3 stays removed (it would
    // double-pad). The themed background is painted here as before.
    Column(
        Modifier.fillMaxSize()
            .background(So.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        // Header: back, title, route badge, master toggle.
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = So.Text)
            }
            Text(
                "Equalizer", color = So.Text, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f),
            )
            Text(
                AudioRoutes.label(route), color = So.OnAccent,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(So.Accent)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = DspRuntime.effectsEnabled,
                onCheckedChange = { DspRuntime.effectsEnabled = it; persist() },
                colors = SwitchDefaults.colors(checkedThumbColor = So.OnAccent, checkedTrackColor = So.Accent),
                modifier = Modifier.semantics { contentDescription = "Overall equalizer effects" },
            )
        }
        if (!DspRuntime.effectsEnabled) {
            Text(
                "All equalizer effects are off for ${AudioRoutes.label(route)}.",
                color = So.Muted, modifier = Modifier.padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (bitPerfect) {
            Text(
                "BIT-PERFECT active — USB DAC direct profile found; EQ and ReplayGain are bypassed.",
                color = So.Accent, modifier = Modifier.padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // ---------- Card 1 (v1.1.30): Sound Tuner ----------
        EqCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Sound Tuner", color = So.Text, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                Text(
                    "Preset · ${settings.eqPresetName}", color = So.Accent,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = DspRuntime.eqEnabled,
                    onCheckedChange = {
                        DspRuntime.eqEnabled = it
                        // v1.1.30: turning the tuner on is an explicit
                        // user action, so it also enables the overall
                        // effects gate for this route. The old double
                        // gate made EQ edits inaudible.
                        if (it) DspRuntime.effectsEnabled = true
                        persist()
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = So.OnAccent, checkedTrackColor = So.Accent),
                    modifier = Modifier.semantics { contentDescription = "Sound tuner" },
                )
            }
            Spacer(Modifier.height(8.dp))
            EqCurve(
                gains = DspRuntime.bandGains,
                enabled = DspRuntime.effectsEnabled && DspRuntime.eqEnabled,
                modifier = Modifier.fillMaxWidth().height(92.dp),
            )
            // Tuner profiles (dedicated-player style preset curves).
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DspLogic.TUNER_PROFILES.forEach { (name, gains) ->
                    FilterChip(
                        selected = settings.tunerProfile == name,
                        onClick = {
                            settings.tunerProfile = name
                            DspRuntime.bandGains = DspLogic.tunerCurve(
                                gains, settings.tunerIntensity,
                                settings.tunerBassDb, settings.tunerMidDb, settings.tunerTrebleDb,
                            )
                            DspRuntime.eqEnabled = true
                            DspRuntime.effectsEnabled = true
                            settings.eqPresetName = name
                            persist()
                        },
                        label = { Text(name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
            }
            Text(
                "Intensity: ${(settings.tunerIntensity * 100).toInt()}%",
                color = So.Text, modifier = Modifier.padding(top = 4.dp),
            )
            Slider(
                value = settings.tunerIntensity,
                onValueChange = {
                    settings.tunerIntensity = it
                    val gains = DspLogic.TUNER_PROFILES
                        .firstOrNull { p -> p.first == settings.tunerProfile }?.second ?: FloatArray(10)
                    DspRuntime.bandGains = DspLogic.tunerCurve(
                        gains, it, settings.tunerBassDb, settings.tunerMidDb, settings.tunerTrebleDb,
                    )
                    live()
                },
                onValueChangeFinished = { persist() },
                valueRange = 0f..1f,
                enabled = DspRuntime.effectsEnabled && DspRuntime.eqEnabled,
                colors = SliderDefaults.colors(thumbColor = So.Accent, activeTrackColor = So.Accent),
            )
            listOf(
                Triple("Bass", settings.tunerBassDb) { v: Float -> settings.tunerBassDb = v },
                Triple("Mid", settings.tunerMidDb) { v: Float -> settings.tunerMidDb = v },
                Triple("Treble", settings.tunerTrebleDb) { v: Float -> settings.tunerTrebleDb = v },
            ).forEach { (label, value, set) ->
                Text("$label: ${formatDb(value)} dB", color = So.Text)
                Slider(
                    value = value,
                    onValueChange = {
                        set(it)
                        val gains = DspLogic.TUNER_PROFILES
                            .firstOrNull { p -> p.first == settings.tunerProfile }?.second ?: FloatArray(10)
                        DspRuntime.bandGains = DspLogic.tunerCurve(
                            gains, settings.tunerIntensity,
                            settings.tunerBassDb, settings.tunerMidDb, settings.tunerTrebleDb,
                        )
                        live()
                    },
                    onValueChangeFinished = { persist() },
                    valueRange = -6f..6f,
                    enabled = DspRuntime.effectsEnabled && DspRuntime.eqEnabled,
                    colors = SliderDefaults.colors(thumbColor = So.Accent, activeTrackColor = So.Accent),
                )
            }
            Text(
                "Fine bands", color = So.Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                DspLogic.BAND_FREQS.forEachIndexed { i, freq ->
                    VerticalBandSlider(
                        freqLabel = if (freq >= 1000) "${freq / 1000}K" else "$freq",
                        gainDb = DspRuntime.bandGains[i],
                        enabled = DspRuntime.effectsEnabled && DspRuntime.eqEnabled,
                        onChange = { v ->
                            DspRuntime.bandGains[i] = v
                            settings.eqPresetName = "Custom"
                            live()
                        },
                        onChangeEnd = { persist() },
                    )
                }
            }
            // Presets
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                allPresets.forEach { preset ->
                    FilterChip(
                        selected = settings.eqPresetName == preset.name,
                        onClick = {
                            DspRuntime.applyPreset(preset, settings)
                            DspRuntime.eqEnabled = true
                            // v1.1.30: picking a preset is explicit, so
                            // the overall gate follows it on.
                            DspRuntime.effectsEnabled = true
                            settings.eqEnabled = true
                            persist()
                        },
                        label = { Text(preset.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = saveName, onValueChange = { saveName = it },
                    // v1.1.9: placeholder can never wrap (input sweep).
                    placeholder = {
                        Text(
                            "Preset name", maxLines = 1, softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    if (saveName.isNotBlank()) {
                        ui.store.saveCustomEqPreset(
                            EqPreset(
                                name = saveName.trim(),
                                bandGainsDb = DspRuntime.bandGains.toList(),
                                preampDb = DspRuntime.preampDb,
                                bassBoost = DspRuntime.bassBoostPct,
                                virtualizer = DspRuntime.virtualizerPct,
                            ),
                        )
                        settings.eqPresetName = saveName.trim()
                        saveName = ""
                        persist()
                    }
                }) { Text("Save", color = So.Accent) }
            }
            val selectedCustom = customPresets.firstOrNull { it.name == settings.eqPresetName }
            if (selectedCustom != null) {
                TextButton(onClick = {
                    ui.store.deleteCustomEqPreset(selectedCustom.id)
                    settings.eqPresetName = "Flat"
                    persist()
                }) { Text("Delete preset '${selectedCustom.name}'", color = So.Error) }
            }
            // Preamp
            Text(
                "Preamp: ${formatDb(DspRuntime.preampDb)} dB" +
                    if (DspRuntime.autoPreamp) {
                        " (auto-preamp ${formatDb(DspLogic.autoPreampDb(DspRuntime.bandGains).toFloat())} dB)"
                    } else "",
                color = So.Text, modifier = Modifier.padding(top = 8.dp),
            )
            Slider(
                value = DspRuntime.preampDb, onValueChange = {
                    DspRuntime.preampDb = it
                    // v1.1.3 (item 11): a manual edit marks the preset
                    // "Custom" — a stale name on edited state was the
                    // Flat-with-−0.8 dB bug.
                    settings.eqPresetName = "Custom"
                    live()
                },
                onValueChangeFinished = { persist() },
                valueRange = -12f..12f,
                enabled = DspRuntime.effectsEnabled && DspRuntime.eqEnabled,
                colors = SliderDefaults.colors(thumbColor = So.Accent, activeTrackColor = So.Accent),
            )
        }

        // ---------- Card 2 (v1.1.18): Adaptive Hearing ----------
        EqCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Adaptive Hearing", color = So.Text, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                if (DspRuntime.hasHearingProfile) {
                    Text(
                        hearingSourceLabel(),
                        color = So.Accent, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(
                "Sound shaped to your ears", color = So.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            HearingCurve(
                leftGains = DspRuntime.hearingLeftBands,
                rightGains = DspRuntime.hearingRightBands,
                hasProfile = DspRuntime.hasHearingProfile,
                modifier = Modifier.fillMaxWidth().height(92.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("— Left ear", color = So.Accent, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(12.dp))
                Text("— Right ear", color = So.Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                if (DspRuntime.hasTestProfile) {
                    Text(
                        "Test · " + java.text.SimpleDateFormat(
                            "d MMM", java.util.Locale.US,
                        ).format(java.util.Date(DspRuntime.hearingTestTakenMs)),
                        color = So.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (!DspRuntime.hasHearingProfile) {
                Text(
                    "Take the 1-minute test, or pick an age preset — " +
                        "the profile corrects each ear separately.",
                    color = So.Muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            ToggleRow(
                title = "Personal profile",
                // The switch IS the Samsung Preview A/B: Personalized
                // (profile on) against Original (profile off),
                // audible live on the song playing now.
                subtitle = when {
                    !DspRuntime.effectsEnabled -> "Saved — overall effects off"
                    DspRuntime.hearingEnabled -> "Personalized — applies under your EQ"
                    else -> "Original — profile off"
                },
                checked = DspRuntime.hearingEnabled,
                onCheckedChange = { DspRuntime.hearingEnabled = it; persist() },
            )
            // Source chips: the test profile (its own slot) + age presets.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (DspRuntime.hasTestProfile) {
                    FilterChip(
                        selected = DspRuntime.hearingSource == DspLogic.HEARING_SOURCE_TEST,
                        onClick = {
                            DspRuntime.applyHearingProfile(
                                settings, DspLogic.HEARING_SOURCE_TEST,
                                DspRuntime.hearingTestLeftLifts,
                                DspRuntime.hearingTestRightLifts,
                                isTestResult = false,
                            )
                            live()
                        },
                        label = { Text("My test") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
                listOf(
                    DspLogic.HEARING_SOURCE_UNDER30 to "Under 30",
                    DspLogic.HEARING_SOURCE_AGE3060 to "30 to 60",
                    DspLogic.HEARING_SOURCE_OVER60 to "Over 60",
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = DspRuntime.hearingSource == key,
                        onClick = {
                            val lifts = DspLogic.agePresetLifts(key)
                            DspRuntime.applyHearingProfile(
                                settings, key, lifts, lifts, isTestResult = false,
                            )
                            live()
                        },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
            }
            // Samsung's Clear / Soft preference over the profile.
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Sound preference", color = So.Text,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.weight(1f))
                listOf(
                    DspLogic.CLEAR_SOFT_CLEAR to "Clear",
                    DspLogic.CLEAR_SOFT_SOFT to "Soft",
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = DspRuntime.hearingClearSoft == key,
                        onClick = {
                            DspRuntime.setHearingClearSoft(
                                settings,
                                if (DspRuntime.hearingClearSoft == key) {
                                    DspLogic.CLEAR_SOFT_NONE
                                } else {
                                    key
                                },
                            )
                            live()
                        },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = So.Accent, selectedLabelColor = So.OnAccent,
                        ),
                    )
                }
            }
            androidx.compose.material3.Button(
                onClick = onOpenHearingTest,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = So.Accent, contentColor = So.OnAccent,
                ),
            ) {
                Text(
                    if (DspRuntime.hasTestProfile) "Retake Hearing Test" else "Start Hearing Test",
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // ---------- Card 3 (v1.1.18): Tone ----------
        EqCard {
            CardTitle("Tone")
            BalanceDial(
                negativeLabel = "Bass", positiveLabel = "Treble",
                value = DspRuntime.toneBassTreble,
                onChange = { DspRuntime.toneBassTreble = it; live() },
                onChangeEnd = { persist() },
            )
            BalanceDial(
                negativeLabel = "Instrument", positiveLabel = "Vocal",
                value = DspRuntime.toneInstrumentVocal,
                onChange = { DspRuntime.toneInstrumentVocal = it; live() },
                onChangeEnd = { persist() },
            )
        }

        // ---------- Card 4: Protection ----------
        EqCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Protection", color = So.Text, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                // v1.1.30: headroom must include auto-preamp, or the
                // readout overstates clipping risk when protection
                // is already compensating.
                val headroom = DspLogic.headroomDb(
                    DspLogic.effectivePreampDb(
                        DspRuntime.preampDb, DspRuntime.autoPreamp, DspRuntime.bandGains,
                    ).toFloat(),
                    DspRuntime.bandGains, 0,
                )
                Text(
                    "Headroom ${formatDb1(headroom.toFloat())} dB", color = So.Accent,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(4.dp))
            ToggleRow(
                title = "Limiter", subtitle = "Anti-clip · ceiling −1.0 dB",
                checked = DspRuntime.limiterEnabled,
                onCheckedChange = { DspRuntime.limiterEnabled = it; persist() },
            )
            ToggleRow(
                title = "Auto-preamp", subtitle = "Matches loudest band",
                checked = DspRuntime.autoPreamp,
                onCheckedChange = { DspRuntime.autoPreamp = it; persist() },
            )
            Text(
                "Headroom is computed from your current gains.",
                color = So.Muted, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // ---------- Card 5: Output ----------
        EqCard {
            CardTitle("Output")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Balance", color = So.Text)
                    Text(
                        "Left / right channel", color = So.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    balanceLabel(DspRuntime.balance), color = So.Accent,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Slider(
                value = DspRuntime.balance,
                onValueChange = { DspRuntime.balance = it; live() },
                onValueChangeFinished = { persist() },
                valueRange = -1f..1f,
                colors = SliderDefaults.colors(thumbColor = So.Accent, activeTrackColor = So.Accent),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("AutoEq profile", color = So.Text)
                    Text(
                        "Correction for your headphones", color = So.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    if (settings.eqPresetName == "AutoEq import") "Imported profile" else "None",
                    color = So.Text,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        .background(So.Elevated)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = { importLauncher.launch(arrayOf("text/plain", "text/*", "*/*")) }) {
                Text("Import AutoEq (.txt)", color = So.Accent)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Per-output preset", color = So.Text)
                    Text(
                        "This EQ applies to", color = So.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val assigned = settings.routePresetName(route)
                Text(
                    "${AudioRoutes.label(route)} · ${assigned.ifBlank { "—" }}",
                    color = So.Text,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        .background(So.Elevated)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = {
                settings.setRoutePresetName(route, settings.eqPresetName)
                importMsg = "'${settings.eqPresetName}' will auto-apply on ${AudioRoutes.label(route)} output"
                refresh++
            }) { Text("Use current preset for this output", color = So.Accent) }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = {
                DspRuntime.applyPreset(DspLogic.BUILT_IN_PRESETS.first(), settings)
                DspRuntime.preampDb = 0f
                DspRuntime.balance = 0f
                // v1.1.30: reset restores protection ON (the old
                // reset silently disabled the limiter) and centres
                // Tone + tuner controls.
                DspRuntime.limiterEnabled = true
                DspRuntime.autoPreamp = true
                DspRuntime.toneBassTreble = 0
                DspRuntime.toneInstrumentVocal = 0
                settings.tunerProfile = "Flat"
                settings.tunerIntensity = 1f
                settings.tunerBassDb = 0f
                settings.tunerMidDb = 0f
                settings.tunerTrebleDb = 0f
                persist()
            }) { Text("Reset all", color = So.Error) }
        }
        importMsg?.let {
            Text(it, color = So.Muted, style = MaterialTheme.typography.bodySmall)
        }
        // observe refresh so edits recompose
        Spacer(Modifier.height((refresh % 2).dp + 16.dp))
    }
}

/** One EQ3 card: rounded surface with a border, generous inner padding. */
@Composable
private fun EqCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(So.Surface)
            .border(1.dp, So.Border, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text, color = So.Text, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = So.Text)
            Text(subtitle, color = So.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked, onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = So.OnAccent, checkedTrackColor = So.Accent),
        )
    }
}

/** The active hearing profile's source, for the card header. */
private fun hearingSourceLabel(): String = when (DspRuntime.hearingSource) {
    DspLogic.HEARING_SOURCE_TEST -> "My test"
    DspLogic.HEARING_SOURCE_UNDER30 -> "Under 30"
    DspLogic.HEARING_SOURCE_AGE3060 -> "30 to 60"
    DspLogic.HEARING_SOURCE_OVER60 -> "Over 60"
    else -> ""
}

/**
 * v1.1.18: one SoundAlive balance dial — the negative side's label
 * at the left end, the positive side's at the right, the readout
 * ("Bass +3" / "Balanced" / "Treble +2") in accent between them.
 * The slider is a −50..+50 axis in steps of 5; centre is identity.
 */
@Composable
private fun BalanceDial(
    negativeLabel: String,
    positiveLabel: String,
    value: Int,
    onChange: (Int) -> Unit,
    onChangeEnd: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(negativeLabel, color = So.Muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Text(
            DspLogic.toneValueLabel(value, negativeLabel, positiveLabel),
            color = So.Accent, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.weight(1f))
        Text(positiveLabel, color = So.Muted, style = MaterialTheme.typography.bodyMedium)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange((it / 5f).roundToInt() * 5) },
        onValueChangeFinished = onChangeEnd,
        valueRange = -50f..50f,
        steps = 19,
        colors = SliderDefaults.colors(thumbColor = So.Accent, activeTrackColor = So.Accent),
    )
}

/**
 * v1.1.18: the per-ear hearing curves — the response of each ear's
 * correction cascade drawn from the REAL band gains (the same
 * [DspLogic.responseCurveDb] maths as the EQ curve), left ear in
 * accent, right ear in muted. Lifts are ≥ 0, so 0 dB sits low and
 * +12 dB at the top. Without a profile both lines rest flat at 0.
 * Shared with the hearing-test screen (its live curve).
 */
@Composable
fun HearingCurve(
    leftGains: FloatArray,
    rightGains: FloatArray,
    hasProfile: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = So.Accent
    val muted = So.Muted
    val border = So.Border
    val leftSnap = remember(leftGains, leftGains.contentHashCode()) { leftGains.copyOf() }
    val rightSnap = remember(rightGains, rightGains.contentHashCode()) { rightGains.copyOf() }
    Canvas(modifier.background(So.Background.copy(alpha = 0.35f))) {
        val w = size.width
        val h = size.height
        val zeroY = h * 0.85f
        fun yFor(db: Double): Float =
            (zeroY - (db / 12.0).toFloat() * (h * 0.75f)).coerceIn(0f, h)
        drawLine(
            color = border, start = Offset(0f, zeroY), end = Offset(w, zeroY),
            strokeWidth = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        )
        val points = 64
        val freqs = DoubleArray(points) { i ->
            20.0 * Math.pow(1000.0, i.toDouble() / (points - 1))
        }
        fun drawCurve(gains: FloatArray, color: androidx.compose.ui.graphics.Color) {
            val db = DspLogic.responseCurveDb(gains, 48000, freqs)
            val line = Path()
            for (i in 0 until points) {
                val x = (i.toFloat() / (points - 1)) * w
                val y = yFor(db[i])
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            drawPath(line, color = color, style = Stroke(width = 2.5f))
        }
        if (hasProfile) {
            drawCurve(rightSnap, muted)
            drawCurve(leftSnap, accent)
        } else {
            drawCurve(FloatArray(10), muted)
        }
    }
}

/**
 * The live frequency-response curve: magnitude sum of the ten real
 * peaking biquads (48 kHz reference rate, the value is drawn from
 * [DspLogic.responseCurveDb]), filled under the line, with a dashed
 * flat 0 dB bypass reference. Y axis spans ±12 dB.
 */
@Composable
private fun EqCurve(gains: FloatArray, enabled: Boolean, modifier: Modifier = Modifier) {
    val accent = So.Accent
    val muted = So.Muted
    val border = So.Border
    val curveColor = if (enabled) accent else muted
    // Snapshot the gains: DspRuntime.bandGains is a live array.
    val snapshot = remember(gains, gains.contentHashCode()) { gains.copyOf() }
    Canvas(modifier.background(So.Background.copy(alpha = 0.35f))) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        fun yFor(db: Double): Float = midY - (db / 12.0).toFloat() * (h / 2f)
        // Dashed flat (bypass) reference at 0 dB.
        drawLine(
            color = border, start = Offset(0f, midY), end = Offset(w, midY),
            strokeWidth = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        )
        val points = 64
        val freqs = DoubleArray(points) { i ->
            20.0 * Math.pow(1000.0, i.toDouble() / (points - 1)) // 20 Hz .. 20 kHz, log
        }
        val db = DspLogic.responseCurveDb(snapshot, 48000, freqs)
        val line = Path()
        val fill = Path()
        for (i in 0 until points) {
            val x = (i.toFloat() / (points - 1)) * w
            val y = yFor(db[i]).coerceIn(0f, h)
            if (i == 0) {
                line.moveTo(x, y)
                fill.moveTo(x, y)
            } else {
                line.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, h)
        fill.lineTo(0f, h)
        fill.close()
        drawPath(fill, color = curveColor.copy(alpha = 0.15f))
        drawPath(line, color = curveColor, style = Stroke(width = 2.5f))
    }
}

private fun formatDb(v: Float): String =
    if (v == v.toInt().toFloat()) v.toInt().toString() else "%.1f".format(v)

private fun formatDb1(v: Float): String = "%.1f".format(v)

private fun balanceLabel(balance: Float): String {
    val pct = kotlin.math.round(balance * 100).toInt()
    return when {
        pct == 0 -> "C"
        pct < 0 -> "L${-pct}"
        else -> "R$pct"
    }
}

/** Custom vertical band slider: centre = 0 dB, top = +12, bottom = −12. */
@Composable
private fun VerticalBandSlider(
    freqLabel: String,
    gainDb: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onChangeEnd: () -> Unit,
) {
    val heightDp = 150
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            (if (gainDb > 0) "+" else "") + formatDb(gainDb),
            color = if (enabled) So.Text else So.Muted,
            style = MaterialTheme.typography.labelSmall,
        )
        Box(
            Modifier.width(34.dp).height(heightDp.dp)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { offset ->
                            val frac = (offset.y / size.height).coerceIn(0f, 1f)
                            onChange(DspLogic.bandSliderGainDb(frac))
                        },
                        onDrag = { change, _ ->
                            val frac = (change.position.y / size.height).coerceIn(0f, 1f)
                            onChange(DspLogic.bandSliderGainDb(frac))
                        },
                        onDragEnd = { onChangeEnd() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // Pill track
            Box(
                Modifier.width(26.dp).height(heightDp.dp)
                    .clip(RoundedCornerShape(13.dp)).background(So.Elevated),
            )
            // Centre (0 dB) tick
            Box(Modifier.width(30.dp).height(1.dp).background(So.Border).align(Alignment.Center))
            // Fill from centre to thumb
            val frac = (gainDb / 24f).coerceIn(-0.5f, 0.5f) // +up, −down, of full height
            val fillDp = kotlin.math.abs(frac) * heightDp
            if (fillDp > 0.5f) {
                Box(
                    Modifier.width(26.dp).height(fillDp.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (enabled) So.Accent.copy(alpha = 0.55f) else So.Muted)
                        .align(Alignment.Center)
                        .offset(y = if (frac >= 0) (-fillDp / 2).dp else (fillDp / 2).dp),
                )
            }
            // Thumb: white knob with an accent ring (mock style)
            Box(
                Modifier.size(22.dp)
                    .clip(CircleShape)
                    .background(if (enabled) So.Text else So.Muted)
                    .border(3.dp, if (enabled) So.Accent else So.Border, CircleShape)
                    .align(Alignment.Center)
                    .offset(y = (-frac * heightDp).dp),
            )
        }
        Text(freqLabel, color = So.Muted, style = MaterialTheme.typography.labelSmall)
    }
}
