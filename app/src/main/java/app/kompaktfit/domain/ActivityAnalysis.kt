package app.kompaktfit.domain

import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.fit.RunSplit
import app.kompaktfit.fit.SplitCalculator
import kotlin.math.roundToInt

data class ChartPoint(
    val progress: Float,
    val value: Float,
)

data class ActivityAnalysis(
    val averagePaceSeconds: Double?,
    val fastestPaceSeconds: Double?,
    val slowestPaceSeconds: Double?,
    val fastestSplitIndex: Int?,
    val slowestSplitIndex: Int?,
    val minimumElevationMeters: Double?,
    val maximumElevationMeters: Double?,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val maximumSpeedMetersPerSecond: Double?,
    val minimumHeartRate: Int?,
    val maximumHeartRate: Int?,
    val minimumCadence: Int?,
    val maximumCadence: Int?,
    val averageGpsAccuracyMeters: Double?,
    val poorGpsPointPercent: Int,
    val pausedMillis: Long,
    val splits: List<RunSplit>,
    val paceChart: List<ChartPoint>,
    val elevationChart: List<ChartPoint>,
    val heartRateChart: List<ChartPoint>,
)

object ActivityAnalyzer {
    fun analyze(
        run: RunEntity,
        points: List<TrackPointEntity>,
        splitDistanceMeters: Double,
    ): ActivityAnalysis {
        if (points.isEmpty()) return empty()
        val splits = SplitCalculator.calculate(points, splitDistanceMeters)
        val completeSplitPaces = splits
            .filter { it.distanceMeters >= splitDistanceMeters * 0.8 && it.movingMillis > 0 }
            .mapIndexed { _, split ->
                (split.movingMillis / 1_000.0) / (split.distanceMeters / splitDistanceMeters)
            }
        val fastest = completeSplitPaces.minOrNull()
        val slowest = completeSplitPaces.maxOrNull()
        val splitPaces = splits.associateWith {
            if (it.distanceMeters > 0 && it.movingMillis > 0) {
                (it.movingMillis / 1_000.0) / (it.distanceMeters / splitDistanceMeters)
            } else {
                null
            }
        }
        val elevations = points.mapNotNull { it.altitudeMeters }
        val heartRates = points.mapNotNull { it.heartRateBpm }
        val cadences = points.mapNotNull { it.cadenceRpm }
        val totalDistance = points.last().distanceMeters.coerceAtLeast(1.0)

        return ActivityAnalysis(
            averagePaceSeconds = RunMath.paceForUnit(run.distanceMeters, run.movingMillis, splitDistanceMeters),
            fastestPaceSeconds = fastest,
            slowestPaceSeconds = slowest,
            fastestSplitIndex = splitPaces.entries.firstOrNull { it.value == fastest }?.key?.let {
                splits.indexOf(it) + 1
            },
            slowestSplitIndex = splitPaces.entries.firstOrNull { it.value == slowest }?.key?.let {
                splits.indexOf(it) + 1
            },
            minimumElevationMeters = elevations.minOrNull(),
            maximumElevationMeters = elevations.maxOrNull(),
            elevationGainMeters = run.ascentMeters,
            elevationLossMeters = run.descentMeters,
            maximumSpeedMetersPerSecond = points.mapNotNull { it.speedMetersPerSecond }.maxOrNull(),
            minimumHeartRate = heartRates.minOrNull(),
            maximumHeartRate = heartRates.maxOrNull(),
            minimumCadence = cadences.minOrNull(),
            maximumCadence = cadences.maxOrNull(),
            averageGpsAccuracyMeters = points.map { it.accuracyMeters.toDouble() }.average()
                .takeIf { it.isFinite() },
            poorGpsPointPercent = (
                points.count { it.accuracyMeters > 35f }.toDouble() / points.size * 100
            ).roundToInt(),
            pausedMillis = (run.elapsedMillis - run.movingMillis).coerceAtLeast(0),
            splits = splits,
            paceChart = downsample(points.mapNotNull { point ->
                point.speedMetersPerSecond
                    ?.takeIf { it > 0.1 }
                    ?.let { speed -> ChartPoint((point.distanceMeters / totalDistance).toFloat(), speed.toFloat()) }
            }),
            elevationChart = downsample(points.mapNotNull { point ->
                point.altitudeMeters?.let {
                    ChartPoint((point.distanceMeters / totalDistance).toFloat(), it.toFloat())
                }
            }),
            heartRateChart = downsample(points.mapNotNull { point ->
                point.heartRateBpm?.let {
                    ChartPoint((point.distanceMeters / totalDistance).toFloat(), it.toFloat())
                }
            }),
        )
    }

    private fun downsample(values: List<ChartPoint>, maximum: Int = 120): List<ChartPoint> {
        if (values.size <= maximum) return values
        val step = values.size / maximum.toDouble()
        return (0 until maximum).map { values[(it * step).toInt()] }
    }

    private fun empty() = ActivityAnalysis(
        averagePaceSeconds = null,
        fastestPaceSeconds = null,
        slowestPaceSeconds = null,
        fastestSplitIndex = null,
        slowestSplitIndex = null,
        minimumElevationMeters = null,
        maximumElevationMeters = null,
        elevationGainMeters = 0.0,
        elevationLossMeters = 0.0,
        maximumSpeedMetersPerSecond = null,
        minimumHeartRate = null,
        maximumHeartRate = null,
        minimumCadence = null,
        maximumCadence = null,
        averageGpsAccuracyMeters = null,
        poorGpsPointPercent = 0,
        pausedMillis = 0,
        splits = emptyList(),
        paceChart = emptyList(),
        elevationChart = emptyList(),
        heartRateChart = emptyList(),
    )
}
