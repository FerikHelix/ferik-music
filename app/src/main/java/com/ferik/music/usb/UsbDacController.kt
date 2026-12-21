package com.ferik.music.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import com.ferik.music.data.PrefsRepository
import org.ostrichbat2k.usbdac.UsbAudioManager
import org.ostrichbat2k.usbdac.UsbAudioManagerImpl
import org.ostrichbat2k.usbdac.UsbDacPreferences
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Bridges app settings to libusbdac's [UsbDacPreferences] contract and owns
 * the (lazily created) [UsbAudioManager]. Discovery via `start()` only runs
 * once the user enables bypass or opens the audio-output screen — passive
 * playback wiring (the routing sink) must not start USB discovery.
 */
class UsbDacController(context: Context, private val prefs: PrefsRepository) : UsbDacPreferences {

    private val appContext = context.applicationContext
    private val listeners = CopyOnWriteArrayList<UsbDacPreferences.Listener>()

    @Volatile
    private var managerInstance: UsbAudioManager? = null

    @Volatile
    private var started = false

    /** The manager (created without starting discovery until [ensureStarted]). */
    val manager: UsbAudioManager
        get() = managerInstance ?: synchronized(this) {
            managerInstance ?: UsbAudioManagerImpl(appContext, this).also { managerInstance = it }
        }

    fun ensureStarted() {
        if (!started) {
            started = true
            manager.start()
        }
    }

    fun setBypassEnabled(enabled: Boolean) {
        if (enabled) ensureStarted()
        prefs.setUsbBypassEnabled(enabled)
        listeners.forEach { listener ->
            if (enabled) {
                listener.onUsbEnabledChanged()
                listener.onBitPerfectModeChanged()
            } else {
                listener.onUsbEnabledChanged()
                listener.onBitPerfectModeChanged()
            }
        }
        if (!enabled) managerInstance?.releaseClaim(delayMs = 0)
    }

    fun requestPermission(device: UsbDevice) {
        ensureStarted()
        manager.requestPermission(device)
    }

    // -- UsbDacPreferences (backed by PrefsRepository) ---------------------

    override val enabled: Boolean get() = prefs.usbBypassEnabled.value
    override val bitPerfectMode: Boolean get() = prefs.usbBypassEnabled.value

    override var volumeDb: Int?
        get() = prefs.usbVolumeDb.value
        set(value) = prefs.setUsbVolumeDb(value)

    override val abxTestMode: Boolean = false
    override val volumeStepPercent: Int = 5
    override val maxVolumePercent: Int = UsbDacPreferences.DEFAULT_MAX_VOLUME_PERCENT
    override val manualReleaseControl: Boolean = false

    override fun registerListener(listener: UsbDacPreferences.Listener) {
        listeners.addIfAbsent(listener)
    }

    override fun unregisterListener(listener: UsbDacPreferences.Listener) {
        listeners.remove(listener)
    }
}
