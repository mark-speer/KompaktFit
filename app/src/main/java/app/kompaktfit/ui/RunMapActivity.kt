package app.kompaktfit.ui

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.domain.RunMath
import app.kompaktfit.fit.SplitCalculator
import app.kompaktfit.domain.ActivityType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RunMapActivity : AppCompatActivity() {
    private lateinit var map: MapView
    private var boundingBox: BoundingBox? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_run_map)
        map = findViewById(R.id.routeMap)
        configureMap()
        bindControls()
        loadRun()
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
    }

    override fun onPause() {
        map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        map.onDetach()
        super.onDestroy()
    }

    private fun configureMap() {
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(false)
        map.setBuiltInZoomControls(false)
        map.isTilesScaledToDpi = true
        map.minZoomLevel = 3.0
        map.maxZoomLevel = 19.0
        findViewById<TextView>(R.id.mapNetworkStatus).visibility =
            if (hasInternet()) View.GONE else View.VISIBLE
    }

    private fun bindControls() {
        findViewById<Button>(R.id.mapZoomIn).setOnClickListener {
            map.controller.zoomIn()
        }
        findViewById<Button>(R.id.mapZoomOut).setOnClickListener {
            map.controller.zoomOut()
        }
        findViewById<Button>(R.id.mapRecenter).setOnClickListener {
            centerRoute()
        }
    }

    private fun loadRun() {
        val runId = intent.getLongExtra(EXTRA_RUN_ID, -1L)
        if (runId <= 0) {
            finish()
            return
        }
        lifecycleScope.launch {
            val app = application as KompaktFitApplication
            val data = withContext(Dispatchers.IO) { app.database.runDao().runWithPoints(runId) }
            if (data == null || data.points.isEmpty()) {
                finish()
                return@launch
            }
            val date = SimpleDateFormat("EEE, MMM d · HH:mm", Locale.getDefault())
                .format(Date(data.run.startedAtMillis))
            val unitMeters = if (app.preferences.metricUnits) 1_000.0 else 1_609.344
            val unitName = if (app.preferences.metricUnits) "km" else "mi"
            val pace = RunMath.formatPace(
                (data.run.movingMillis / 1_000.0) /
                    (data.run.distanceMeters / unitMeters),
            )
            findViewById<TextView>(R.id.mapTitle).text =
                "${ActivityType.fromStored(data.run.activityType).displayName} · $date"
            findViewById<TextView>(R.id.mapSummary).text =
                "%.2f %s · %s · %s /%s".format(
                    data.run.distanceMeters / unitMeters,
                    unitName,
                    RunMath.formatDuration(data.run.elapsedMillis),
                    pace,
                    unitName,
                )
            renderRoute(data.points)
            renderSplits(data.points, unitMeters, unitName)
        }
    }

    private fun renderRoute(points: List<TrackPointEntity>) {
        val geoPoints = points.map { GeoPoint(it.latitude, it.longitude) }
        val route = Polyline(map).apply {
            setPoints(geoPoints)
            outlinePaint.color = 0xFF000000.toInt()
            outlinePaint.strokeWidth = 9f
            outlinePaint.isAntiAlias = true
            title = getString(R.string.route_map)
        }
        map.overlays.clear()
        map.overlays.add(route)
        addMarker(geoPoints.first(), getString(R.string.start_run))
        addMarker(geoPoints.last(), getString(R.string.finish))
        boundingBox = BoundingBox.fromGeoPoints(geoPoints)
        map.post { centerRoute() }
    }

    private fun renderSplits(
        points: List<TrackPointEntity>,
        unitMeters: Double,
        unitName: String,
    ) {
        val splits = SplitCalculator.calculate(points, unitMeters).mapIndexed { index, split ->
            val distance = split.distanceMeters / unitMeters
            val pace = RunMath.formatPace((split.movingMillis / 1_000.0) / distance)
            "${index + 1}. $pace /$unitName"
        }
        findViewById<TextView>(R.id.mapSplits).text =
            splits.joinToString("    ")
    }

    private fun addMarker(point: GeoPoint, title: String) {
        val marker = Marker(map).apply {
            position = point
            this.title = title
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        map.overlays.add(marker)
    }

    private fun centerRoute() {
        val routeBounds = boundingBox ?: return
        map.zoomToBoundingBox(routeBounds.increaseByScale(1.2f), false, 48)
        map.invalidate()
    }

    private fun hasInternet(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    companion object {
        private const val EXTRA_RUN_ID = "run_id"

        fun intent(context: Context, runId: Long): Intent =
            Intent(context, RunMapActivity::class.java).putExtra(EXTRA_RUN_ID, runId)
    }
}
