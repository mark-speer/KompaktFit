package app.kompaktfit.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.domain.ActivityAnalyzer
import app.kompaktfit.domain.ActivityAnalysis
import app.kompaktfit.domain.ActivityType
import app.kompaktfit.domain.RunMath
import app.kompaktfit.fit.RunSplit
import app.kompaktfit.fit.SplitCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.app.AlertDialog
import android.widget.EditText
import android.widget.LinearLayout
import app.kompaktfit.data.RunEntity

class RunDetailsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_run_details)
        val runId = intent.getLongExtra(EXTRA_RUN_ID, -1L)
        if (runId <= 0) {
            finish()
            return
        }
        bindTabs()
        findViewById<Button>(R.id.detailsOpenMap).setOnClickListener {
            startActivity(RunMapActivity.intent(this, runId))
        }
        findViewById<Button>(R.id.detailsEdit).setOnClickListener { editActivity(runId) }
        load(runId)
    }

    private fun bindTabs() {
        val pages = findViewById<ViewFlipper>(R.id.detailPages)
        findViewById<Button>(R.id.detailsStatsTab).setOnClickListener { pages.displayedChild = 0 }
        findViewById<Button>(R.id.detailsChartsTab).setOnClickListener { pages.displayedChild = 1 }
        findViewById<Button>(R.id.detailsSplitsTab).setOnClickListener { pages.displayedChild = 2 }
    }

    private fun load(runId: Long) {
        lifecycleScope.launch {
            val app = application as KompaktFitApplication
            val data = withContext(Dispatchers.IO) { app.database.runDao().runWithPoints(runId) }
            if (data == null || data.points.isEmpty()) {
                finish()
                return@launch
            }
            val metric = app.preferences.metricUnits
            val unitMeters = if (metric) 1_000.0 else 1_609.344
            val unitName = if (metric) "km" else "mi"
            val elevationUnit = if (metric) "m" else "ft"
            val elevationScale = if (metric) 1.0 else 3.28084
            val analysis = ActivityAnalyzer.analyze(data.run, data.points, unitMeters)
            val date = SimpleDateFormat("EEE, MMM d · HH:mm", Locale.getDefault())
                .format(Date(data.run.startedAtMillis))
            val title = data.run.name?.takeIf { it.isNotBlank() }
                ?: ActivityType.fromStored(data.run.activityType).displayName
            findViewById<TextView>(R.id.detailTitle).text = "$title · $date"
            findViewById<TextView>(R.id.detailSummary).text =
                "%.2f %s · %s elapsed · %s /%s".format(
                    data.run.distanceMeters / unitMeters,
                    unitName,
                    RunMath.formatDuration(data.run.elapsedMillis),
                    RunMath.formatPace(analysis.averagePaceSeconds),
                    unitName,
                )
            renderOverview(
                analysis,
                data.run.distanceMeters / unitMeters,
                unitName,
                elevationScale,
                elevationUnit,
                data.run.notes,
            )
            renderCharts(analysis, unitName)
            val shownSplits = if (data.manualLaps.isEmpty()) {
                analysis.splits
            } else {
                SplitCalculator.calculateManual(data.points, data.manualLaps)
            }
            renderSplits(shownSplits, unitMeters, unitName)
        }
    }

    private fun renderOverview(
        analysis: ActivityAnalysis,
        distanceUnits: Double,
        distanceUnitName: String,
        elevationScale: Double,
        elevationUnitName: String,
        notes: String?,
    ) {
        val value = buildString {
            append("Distance: %.2f %s\n".format(distanceUnits, distanceUnitName))
            append("Average pace: ${RunMath.formatPace(analysis.averagePaceSeconds)} /$distanceUnitName\n")
            append("Best split: ${RunMath.formatPace(analysis.fastestPaceSeconds)}")
            analysis.fastestSplitIndex?.let { append(" (split $it)") }
            append("\n")
            append("Slowest split: ${RunMath.formatPace(analysis.slowestPaceSeconds)}")
            analysis.slowestSplitIndex?.let { append(" (split $it)") }
            append("\n")
            append("Paused/stopped: ${RunMath.formatDuration(analysis.pausedMillis)}\n\n")
            append("Elevation gain: ${(analysis.elevationGainMeters * elevationScale).toInt()} $elevationUnitName\n")
            append("Elevation loss: ${(analysis.elevationLossMeters * elevationScale).toInt()} $elevationUnitName\n")
            append("Elevation range: ${formatElevation(analysis.minimumElevationMeters, elevationScale)}–")
            append("${formatElevation(analysis.maximumElevationMeters, elevationScale)} $elevationUnitName\n\n")
            append("Maximum speed: ${formatSpeed(analysis.maximumSpeedMetersPerSecond, distanceUnitName)}\n")
            append("Heart rate: ${formatRange(analysis.minimumHeartRate, analysis.maximumHeartRate)} bpm\n")
            append("Cadence: ${formatRange(analysis.minimumCadence, analysis.maximumCadence)} rpm\n\n")
            append("Average GPS accuracy: ${analysis.averageGpsAccuracyMeters?.toInt()?.let { "$it m" } ?: "—"}\n")
            append("Poor GPS points (>35 m): ${analysis.poorGpsPointPercent}%")
            if (!notes.isNullOrBlank()) append("\n\nNotes\n$notes")
        }

        findViewById<TextView>(R.id.overviewMetrics).text = value
    }

    private fun editActivity(runId: Long) {
        lifecycleScope.launch {
            val app = application as KompaktFitApplication
            val run = withContext(Dispatchers.IO) { app.database.runDao().run(runId) }
                ?: return@launch
            val types = ActivityType.entries
            val name = EditText(this@RunDetailsActivity).apply {
                hint = getString(R.string.activity_name)
                setText(run.name.orEmpty())
            }
            val notes = EditText(this@RunDetailsActivity).apply {
                hint = getString(R.string.activity_notes)
                setText(run.notes.orEmpty())
                minLines = 3
            }
            var selectedType = ActivityType.fromStored(run.activityType)
            val typeButton = Button(this@RunDetailsActivity).apply {
                text = getString(R.string.activity_type, selectedType.displayName)
                setOnClickListener {
                    AlertDialog.Builder(this@RunDetailsActivity)
                        .setTitle(R.string.choose_activity)
                        .setItems(types.map { it.displayName }.toTypedArray()) { _, index ->
                            selectedType = types[index]
                            text = getString(R.string.activity_type, selectedType.displayName)
                        }
                        .show()
                }
            }
            val content = LinearLayout(this@RunDetailsActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 24, 48, 24)
                addView(name)
                addView(typeButton)
                addView(notes)
            }
            AlertDialog.Builder(this@RunDetailsActivity)
                .setTitle(R.string.edit_activity)
                .setView(content)
                .setPositiveButton(R.string.save) { _, _ ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            app.database.runDao().updateRun(
                                run.copy(
                                    activityType = selectedType.name,
                                    name = name.text.toString().trim().ifBlank { null },
                                    notes = notes.text.toString().trim().ifBlank { null },
                                ),
                            )
                        }
                        load(runId)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun renderCharts(analysis: ActivityAnalysis, unitName: String) {
        findViewById<TextView>(R.id.paceChartLabel).text =
            getString(R.string.speed_over_distance, unitName)
        findViewById<AnalysisChartView>(R.id.paceChart).setData(analysis.paceChart, higherIsBetter = true)
        findViewById<AnalysisChartView>(R.id.elevationChart).setData(analysis.elevationChart)
        if (analysis.heartRateChart.isNotEmpty()) {
            findViewById<View>(R.id.heartRateChartLabel).visibility = View.VISIBLE
            findViewById<AnalysisChartView>(R.id.heartRateChart).apply {
                visibility = View.VISIBLE
                setData(analysis.heartRateChart)
            }
        }
    }

    private fun renderSplits(splits: List<RunSplit>, unitMeters: Double, unitName: String) {
        findViewById<TextView>(R.id.splitsBreakdown).text = splits.mapIndexed { index, split ->
            val distance = split.distanceMeters / unitMeters
            val pace = if (split.distanceMeters > 0) {
                RunMath.paceForUnit(split.distanceMeters, split.movingMillis, unitMeters)
            } else {
                null
            }
            buildString {
                append("%2d  %.2f %s  %s /%s".format(
                    index + 1,
                    distance,
                    unitName,
                    RunMath.formatPace(pace),
                    unitName,
                ))
                append("  (${RunMath.formatDuration(split.elapsedMillis)})")
                split.averageHeartRate?.let { append("\n    HR $it") }
                split.averageCadence?.let { append("  CAD $it") }
                if (split.maxHeartRate != null) append("  max ${split.maxHeartRate}")
                append("\n")
            }
        }.joinToString("\n").ifEmpty { getString(R.string.no_splits) }
    }

    private fun formatElevation(value: Double?, scale: Double): String =
        value?.let { (it * scale).toInt().toString() } ?: "—"

    private fun formatRange(minimum: Int?, maximum: Int?): String =
        if (minimum != null && maximum != null) "$minimum–$maximum" else "—"

    private fun formatSpeed(speed: Double?, unit: String): String {
        if (speed == null) return "—"
        return if (unit == "mi") {
            "%.1f mph".format(speed * 2.23694)
        } else {
            "%.1f km/h".format(speed * 3.6)
        }
    }

    companion object {
        private const val EXTRA_RUN_ID = "run_id"

        fun intent(context: Context, runId: Long): Intent =
            Intent(context, RunDetailsActivity::class.java).putExtra(EXTRA_RUN_ID, runId)
    }
}
