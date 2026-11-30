package app.kompaktfit.data

import android.content.Context
import androidx.core.content.edit
import app.kompaktfit.domain.ActivityType
import android.net.Uri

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

    var activityType: ActivityType
        get() = ActivityType.fromStored(preferences.getString(KEY_ACTIVITY_TYPE, null))
        set(value) = preferences.edit { putString(KEY_ACTIVITY_TYPE, value.name) }

    var fitFolderUri: Uri?
        get() = preferences.getString(KEY_FIT_FOLDER, null)?.let(Uri::parse)
        set(value) = preferences.edit { putString(KEY_FIT_FOLDER, value?.toString()) }

    fun autoPause(type: ActivityType): Boolean =
        preferences.getBoolean("${KEY_AUTO_PAUSE_PREFIX}${type.name}", autoPause)

    fun setAutoPause(type: ActivityType, enabled: Boolean) {
        preferences.edit { putBoolean("${KEY_AUTO_PAUSE_PREFIX}${type.name}", enabled) }
    }

    fun snapshot(): BackupSettings = BackupSettings(
        metricUnits = metricUnits,
        autoPause = autoPause,
        activityType = activityType.name,
        heartRateDeviceAddress = heartRateDeviceAddress,
    )

    fun restore(settings: BackupSettings) {
        metricUnits = settings.metricUnits
        autoPause = settings.autoPause
        activityType = ActivityType.fromStored(settings.activityType)
        heartRateDeviceAddress = settings.heartRateDeviceAddress
    }

    private companion object {
        const val KEY_METRIC_UNITS = "metric_units"
        const val KEY_AUTO_PAUSE = "auto_pause"
        const val KEY_HEART_RATE_DEVICE = "heart_rate_device"
        const val KEY_ACTIVITY_TYPE = "activity_type"
        const val KEY_FIT_FOLDER = "fit_folder"
        const val KEY_AUTO_PAUSE_PREFIX = "auto_pause_"
    }

}

data class BackupSettings(
    val metricUnits: Boolean,
    val autoPause: Boolean,
    val activityType: String,
    val heartRateDeviceAddress: String?,
)
