package app.kompaktfit.ui

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.analytics.HistoryAnalytics
import app.kompaktfit.analytics.PeriodSummary
import app.kompaktfit.analytics.PersonalRecordUnit
import app.kompaktfit.analytics.RunAnalysisInput
import app.kompaktfit.domain.RunMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DashboardActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)
        val pages = findViewById<ViewFlipper>(R.id.dashboardPages)
        findViewById<Button>(R.id.dashboardOverviewTab).setOnClickListener {
            pages.displayedChild = 0
        }
        findViewById<Button>(R.id.dashboardRecordsTab).setOnClickListener {
            pages.displayedChild = 1
        }
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val app = application as KompaktFitApplication
            val inputs = withContext(Dispatchers.IO) {
                app.database.runDao().completedRuns().mapNotNull {
                    app.database.runDao().runWithPoints(it.id)?.let { data ->
                        RunAnalysisInput(data.run, data.points)
                    }
                }
            }
            val metric = app.preferences.metricUnits
            val unit = if (metric) 1_000.0 else 1_609.344
            val unitName = if (metric) "km" else "mi"
            val elevationUnit = if (metric) "m" else "ft"
            val elevationScale = if (metric) 1.0 else 3.28084
            val dashboard = HistoryAnalytics.dashboard(
                runs = inputs,
                nowMillis = System.currentTimeMillis(),
                unitMeters = unit,
            )
            findViewById<TextView>(R.id.dashboardTotals).text = buildString {
                appendSummary("THIS WEEK", dashboard.thisWeek, unit, unitName, elevationScale, elevationUnit)
                val change = dashboard.weeklyDistanceChangePercent
                append("\nWeekly distance trend: ")
                append(change?.let { "%+d%% vs previous week".format(it) } ?: "No previous-week baseline")
                append("\n\n")
                appendSummary("PREVIOUS WEEK", dashboard.previousWeek, unit, unitName, elevationScale, elevationUnit)
                append("\n")
                appendSummary("THIS MONTH", dashboard.thisMonth, unit, unitName, elevationScale, elevationUnit)
                append("\n")
                appendSummary("ALL TIME", dashboard.allTime, unit, unitName, elevationScale, elevationUnit)
            }
            val dates = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            findViewById<TextView>(R.id.dashboardRecords).text = dashboard.records
                .groupBy { it.activityType }
                .entries
                .joinToString("\n\n") { (type, records) ->
                    buildString {
                        append(type.displayName.uppercase())
                        records.forEach { record ->
                            append("\n")
                            append(record.label)
                            append(": ")
                            append(
                                when (record.unit) {
                                    PersonalRecordUnit.METERS ->
                                        "%.2f %s".format(record.value / unit, unitName)
                                    PersonalRecordUnit.MILLISECONDS ->
                                        RunMath.formatDuration(record.value.toLong())
                                    PersonalRecordUnit.PACE_SECONDS ->
                                        "${RunMath.formatPace(record.value)} /$unitName"
                                    PersonalRecordUnit.ELEVATION_METERS ->
                                        "%d %s".format(
                                            (record.value * elevationScale).toInt(),
                                            elevationUnit,
                                        )
                                },
                            )
                            append(" · ")
                            append(dates.format(Date(record.achievedAtMillis)))
                        }
                    }
                }
                .ifEmpty { getString(R.string.no_personal_records) }
        }
    }

    private fun StringBuilder.appendSummary(
        title: String,
        summary: PeriodSummary,
        unit: Double,
        unitName: String,
        elevationScale: Double,
        elevationUnit: String,
    ) {
        append(title)
        append("\n%.2f %s  ·  %d activities\n".format(
            summary.distanceMeters / unit,
            unitName,
            summary.activityCount,
        ))
        append(RunMath.formatDuration(summary.durationMillis))
        append(" moving  ·  ")
        append((summary.elevationGainMeters * elevationScale).toInt())
        append(" $elevationUnit gain\n")
    }
}
