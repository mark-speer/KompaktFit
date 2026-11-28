package app.kompaktfit.domain

import com.garmin.fit.Sport
import com.garmin.fit.SubSport

enum class ActivityType(
    val displayName: String,
    val fitSport: Sport,
    val fitSubSport: SubSport,
    val maxPlausibleSpeedMetersPerSecond: Double,
    val autoPauseSpeedMetersPerSecond: Double,
    val autoResumeSpeedMetersPerSecond: Double,
) {
    ROAD_RUN(
        "Road run",
        Sport.RUNNING,
        SubSport.STREET,
        12.0,
        0.55,
        1.0,
    ),
    TRAIL_RUN(
        "Trail run",
        Sport.RUNNING,
        SubSport.TRAIL,
        12.0,
        0.45,
        0.9,
    ),
    ROAD_RIDE(
        "Road bike",
        Sport.CYCLING,
        SubSport.ROAD,
        35.0,
        1.2,
        2.0,
    ),
    MOUNTAIN_BIKE(
        "Mountain bike",
        Sport.CYCLING,
        SubSport.MOUNTAIN,
        28.0,
        0.8,
        1.6,
    ),
    GRAVEL_RIDE(
        "Gravel bike",
        Sport.CYCLING,
        SubSport.GRAVEL_CYCLING,
        30.0,
        1.0,
        1.8,
    ),
    WALK(
        "Walk",
        Sport.WALKING,
        SubSport.CASUAL_WALKING,
        5.0,
        0.35,
        0.65,
    ),
    HIKE(
        "Hike",
        Sport.HIKING,
        SubSport.GENERIC,
        5.0,
        0.3,
        0.6,
    ),
    ;

    companion object {
        fun fromStored(value: String?): ActivityType =
            entries.firstOrNull { it.name == value } ?: ROAD_RUN
    }
}
