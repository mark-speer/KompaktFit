package app.kompaktfit

import android.app.Application
import app.kompaktfit.ble.BleSensorRepository
import app.kompaktfit.data.AppDatabase
import app.kompaktfit.data.AppPreferences
import org.osmdroid.config.Configuration

class KompaktFitApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val preferences: AppPreferences by lazy { AppPreferences(this) }
    val bleSensors: BleSensorRepository by lazy { BleSensorRepository(this) }

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().load(
            this,
            getSharedPreferences("osmdroid", MODE_PRIVATE),
        )
        Configuration.getInstance().userAgentValue = "KompaktFit/0.1.10"
    }
}
