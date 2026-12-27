package com.sonora.audio.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.sonora.audio.data.DiagLog
import com.sonora.audio.data.DspLogic
import com.sonora.audio.data.SettingsStore

/**
 * Per-output routing (Phase 6): watches audio devices, classifies the
 * active output (SPEAKER / WIRED_HEADSET / BLUETOOTH / USB_DAC), applies
 * the per-route EQ preset when the setting is on, and evaluates USB DAC
 * bit-perfect support via getDirectProfilesForAttributes (API 34+).
 *
 * Bit-perfect honesty note: this app sets the DSP-bypass flag + badge
 * when a direct profile exists for media attributes on a USB route. It
 * does not claim a vendor direct-output path beyond ExoPlayer's normal
 * AudioTrack rendering — see README known limits.
 */
class AudioRouteMonitor(
    context: Context,
    private val settings: SettingsStore,
    private val store: com.sonora.audio.data.LocalStore,
) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var callback: AudioDeviceCallback? = null

    fun start() {
        if (callback != null) return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        callback = cb
        audioManager.registerAudioDeviceCallback(cb, null)
        refresh()
    }

    fun stop() {
        callback?.let { audioManager.unregisterAudioDeviceCallback(it) }
        callback = null
    }

    /** Re-evaluates route + bit-perfect state (also call when the bit-perfect setting toggles). */
    fun refresh() {
        val route = currentRoute()
        val previous = DspRuntime.route.value
        DspRuntime.setRoute(route)
        val supported = route == AudioRoutes.USB_DAC && directProfileSupported()
        DspRuntime.setBitPerfectActive(settings.bitPerfectEnabled && supported)
        if (route != previous) {
            DiagLog.log("route", "Output route: $route (bit-perfect active: ${DspRuntime.bitPerfectActive.value})")
            if (settings.autoSwitchEqRoute) applyRoutePreset(route)
            // v1.1.18: the hearing profile + Tone dials are stored
            // per route — swap the live state to the new route's.
            // v1.1.19: the overall effects switch is per route too
            // (Speaker defaults OFF; other outputs default ON).
            DspRuntime.loadEffectsFrom(settings, route)
            DspRuntime.loadHearingFrom(settings, route)
            DiagLog.log("route", "Overall equalizer effects for $route: ${DspRuntime.effectsEnabled}")
            DspRuntime.bump()
        }
    }

    private fun applyRoutePreset(route: String) {
        val name = settings.routePresetName(route)
        if (name.isBlank()) return
        val all = DspLogic.BUILT_IN_PRESETS + store.customEqPresets()
        val preset = all.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return
        DspRuntime.applyPreset(preset, settings)
        DiagLog.log("route", "Applied EQ preset '${preset.name}' for $route")
    }

    private fun currentRoute(): String {
        val devices = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Throwable) {
            emptyArray()
        }
        var wired = false
        var bluetooth = false
        for (d in devices) {
            when (d.type) {
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET ->
                    return AudioRoutes.USB_DAC
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                    bluetooth = true
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
                    wired = true
            }
        }
        return when {
            bluetooth -> AudioRoutes.BLUETOOTH
            wired -> AudioRoutes.WIRED_HEADSET
            else -> AudioRoutes.SPEAKER
        }
    }

    /** Direct-profile support for music playback attributes (Android 14+ / API 34). */
    private fun directProfileSupported(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            audioManager.getDirectProfilesForAttributes(attrs).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }
}
