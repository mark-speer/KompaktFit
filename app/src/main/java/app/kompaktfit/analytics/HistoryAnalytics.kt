package app.kompaktfit.analytics

import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.domain.ActivityType
import java.util.Calendar
import java.util.TimeZone

data class PeriodSummary(
    val activityCount: Int,
    val distanceMeters: Double,
    val durationMillis: Long,
    val elevationGainMeters: Double,
)

data class PersonalRecord(
    val activityType: ActivityType,
    val label: String,
    val value: Double,
    val unit: PersonalRecordUnit,
    val runId: Long,
    val achievedAtMillis: Long,
)

enum class PersonalRecordUnit {
    METERS,
    MILLISECONDS,
    PACE_SECONDS,
    ELEVATION_METERS,
}

data class DashboardData(
    val thisWeek: PeriodSummary,
    val previousWeek: PeriodSummary,
    val thisMonth: PeriodSummary,
    val allTime: PeriodSummary,
    val weeklyDistanceChangePercent: Int?,
    val records: List<PersonalRecord>,
)

data class RunAnalysisInput(
    val run: RunEntity,
    val points: List<TrackPointEntity>,
)

object HistoryAnalytics {
    fun dashboard(
        runs: List<RunAnalysisInput>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        unitMeters: Double = 1_000.0,
    ): DashboardData {
        val finished = runs.filter { it.run.state == "FINISHED" }
        val calendar = Calendar.getInstance(timeZone)
        calendar.firstDayOfWeek = Calendar.MONDAY
        calendar.timeInMillis = nowMillis
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val today = calendar.clone() as Calendar

        calendar.add(Calendar.DAY_OF_MONTH, -(calendar.get(Calendar.DAY_OF_WEEK) -
            Calendar.MONDAY + 7) % 7)
        val weekStart = calendar.timeInMillis
        val previousWeekStart = weekStart - 7L * DAY_MILLIS
        val monthCalendar = today.clone() as Calendar
        monthCalendar.set(Calendar.DAY_OF_MONTH, 1)
        val monthStart = monthCalendar.timeInMillis

        val thisWeek = summarize(finished.filter { it.run.startedAtMillis >= weekStart })
        val previousWeek = summarize(
            finished.filter {
                it.run.startedAtMillis >= previousWeekStart && it.run.startedAtMillis < weekStart
            },
        )
        val change = if (previousWeek.distanceMeters > 0) {
            (((thisWeek.distanceMeters - previousWeek.distanceMeters) / previousWeek.distanceMeters) * 100)
                .toInt()
        } else if (thisWeek.distanceMeters > 0) {
            null
        } else {
            0
        }
        return DashboardData(
            thisWeek = thisWeek,
            previousWeek = previousWeek,
            thisMonth = summarize(finished.filter { it.run.startedAtMillis >= monthStart }),
            allTime = summarize(finished),
            weeklyDistanceChangePercent = change,
            records = personalRecords(finished, unitMeters),
        )
    }

    fun summarize(inputs: List<RunAnalysisInput>): PeriodSummary = PeriodSummary(
        activityCount = inputs.size,
        distanceMeters = inputs.sumOf { it.run.distanceMeters },
        durationMillis = inputs.sumOf { it.run.movingMillis },
        elevationGainMeters = inputs.sumOf { it.run.ascentMeters },
    )

    fun personalRecords(
        inputs: List<RunAnalysisInput>,
        unitMeters: Double,
    ): List<PersonalRecord> = ActivityType.entries.flatMap { type ->
        val typeRuns = inputs.filter { ActivityType.fromStored(it.run.activityType) == type }
        if (typeRuns.isEmpty()) return@flatMap emptyList()
        val records = mutableListOf<PersonalRecord>()
        typeRuns.maxByOrNull { it.run.distanceMeters }?.let {
            records += record(type, "Longest distance", it.run.distanceMeters, PersonalRecordUnit.METERS, it.run)
        }
        typeRuns.maxByOrNull { it.run.movingMillis }?.let {
            records += record(type, "Longest duration", it.run.movingMillis.toDouble(), PersonalRecordUnit.MILLISECONDS, it.run)
        }
        typeRuns.maxByOrNull { it.run.ascentMeters }?.let {
            records += record(type, "Most elevation gain", it.run.ascentMeters, PersonalRecordUnit.ELEVATION_METERS, it.run)
        }
        bestSegment(typeRuns, unitMeters)?.let { (run, pace) ->
            records += record(type, "Fastest ${unitName(unitMeters)}", pace, PersonalRecordUnit.PACE_SECONDS, run)
        }
        records
    }

    private fun bestSegment(
        runs: List<RunAnalysisInput>,
        targetDistance: Double,
    ): Pair<RunEntity, Double>? {
        var best: Pair<RunEntity, Double>? = null
        runs.forEach { input ->
            val points = input.points.sortedBy { it.distanceMeters }
            var start = 0
            for (end in points.indices) {
                while (start < end &&
                    points[end].distanceMeters - points[start].distanceMeters > targetDistance * 1.02
                ) {
                    start++
                }
                val distance = points[end].distanceMeters - points[start].distanceMeters
                val duration = points[end].movingMillis - points[start].movingMillis
                if (distance >= targetDistance && duration > 0) {
                    val pace = (duration / 1_000.0) / (distance / targetDistance)
                    if (best == null || pace < best!!.second) best = input.run to pace
                }
            }
        }
        return best
    }

    private fun record(
        type: ActivityType,
        label: String,
        value: Double,
        unit: PersonalRecordUnit,
        run: RunEntity,
    ) = PersonalRecord(type, label, value, unit, run.id, run.startedAtMillis)

    private fun unitName(unitMeters: Double) = if (unitMeters < 1_500.0) "1 km" else "1 mile"

    private const val DAY_MILLIS = 86_400_000L
}
