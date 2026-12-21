package com.ferik.music.data

import android.content.Context
import android.content.SharedPreferences
import com.ferik.music.domain.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * All persisted user settings in one platform-`SharedPreferences` wrapper
 * (zero extra dependency — the size budget matters more than the
 * DataStore abstraction for a handful of scalars).
 */
class PrefsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!) }
            .getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _usbBypassEnabled = MutableStateFlow(prefs.getBoolean(KEY_USB_BYPASS, false))
    val usbBypassEnabled: StateFlow<Boolean> = _usbBypassEnabled.asStateFlow()

    private val _usbWarningAcknowledged = MutableStateFlow(prefs.getBoolean(KEY_USB_WARNED, false))
    val usbWarningAcknowledged: StateFlow<Boolean> = _usbWarningAcknowledged.asStateFlow()

    private val _usbVolumeDb = MutableStateFlow(
        if (prefs.contains(KEY_USB_VOLUME_DB)) prefs.getInt(KEY_USB_VOLUME_DB, 0) else null
    )
    val usbVolumeDb: StateFlow<Int?> = _usbVolumeDb.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setUsbBypassEnabled(enabled: Boolean) {
        _usbBypassEnabled.value = enabled
        prefs.edit().putBoolean(KEY_USB_BYPASS, enabled).apply()
    }

    fun setUsbWarningAcknowledged() {
        _usbWarningAcknowledged.value = true
        prefs.edit().putBoolean(KEY_USB_WARNED, true).apply()
    }

    fun setUsbVolumeDb(db: Int?) {
        _usbVolumeDb.value = db
        val editor = prefs.edit()
        if (db == null) editor.remove(KEY_USB_VOLUME_DB) else editor.putInt(KEY_USB_VOLUME_DB, db)
        editor.apply()
    }

    private companion object {
        const val NAME = "ferik_prefs"
        const val KEY_THEME = "theme_mode"
        const val KEY_USB_BYPASS = "usb_bypass_enabled"
        const val KEY_USB_WARNED = "usb_warning_acknowledged"
        const val KEY_USB_VOLUME_DB = "usb_volume_db"
    }
}
