package app.kompaktfit.data

import android.content.Context
import androidx.core.content.edit

class AppPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("kompakt_fit", Context.MODE_PRIVATE)

    var metricUnits: Boolean
        get() = preferences.getBoolean(KEY_METRIC_UNITS, true)
        set(value) = preferences.edit { putBoolean(KEY_METRIC_UNITS, value) }

    var autoPause: Boolean
        get() = preferences.getBoolean(KEY_AUTO_PAUSE, true)
        set(value) = preferences.edit { putBoolean(KEY_AUTO_PAUSE, value) }

    var heartRateDeviceAddress: String?
        get() = preferences.getString(KEY_HEART_RATE_DEVICE, null)
        set(value) = preferences.edit { putString(KEY_HEART_RATE_DEVICE, value) }

    private companion object {
        const val KEY_METRIC_UNITS = "metric_units"
        const val KEY_AUTO_PAUSE = "auto_pause"
        const val KEY_HEART_RATE_DEVICE = "heart_rate_device"
    }
}
