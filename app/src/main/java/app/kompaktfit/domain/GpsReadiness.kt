package app.kompaktfit.domain

data class GpsReadinessState(
    val ready: Boolean,
    val accuracyMeters: Float? = null,
    val provider: String? = null,
    val ageMillis: Long? = null,
    val satellitesInUse: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

object GpsReadiness {
    fun evaluate(
        accuracyMeters: Float?,
        provider: String?,
        locationTimestampMillis: Long?,
        nowMillis: Long,
        satellitesInUse: Int,
        latitude: Double? = null,
        longitude: Double? = null,
    ): GpsReadinessState {
        val age = locationTimestampMillis?.let { (nowMillis - it).coerceAtLeast(0) }
        val ready = accuracyMeters != null &&
            accuracyMeters <= MAX_READY_ACCURACY_METERS &&
            age != null &&
            age <= MAX_READY_AGE_MILLIS
        return GpsReadinessState(
            ready = ready,
            accuracyMeters = accuracyMeters,
            provider = provider,
            ageMillis = age,
            satellitesInUse = satellitesInUse,
            latitude = latitude,
            longitude = longitude,
        )
    }

    const val MAX_READY_ACCURACY_METERS = 80f
    const val MAX_READY_AGE_MILLIS = 10_000L
}
