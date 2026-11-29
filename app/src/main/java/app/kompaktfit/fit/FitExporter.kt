package app.kompaktfit.fit

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.kompaktfit.data.RunWithPoints
import app.kompaktfit.domain.ActivityType
import com.garmin.fit.DateTime
import com.garmin.fit.DeviceInfoMesg
import com.garmin.fit.FileEncoder
import com.garmin.fit.FileIdMesg
import com.garmin.fit.LapMesg
import com.garmin.fit.RecordMesg
import com.garmin.fit.SessionMesg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import androidx.documentfile.provider.DocumentFile
import app.kompaktfit.data.AppPreferences

data class FitExportResult(
    val displayName: String,
    val uri: Uri,
)

class FitExporter(private val context: Context) {
    suspend fun export(runWithPoints: RunWithPoints): FitExportResult = withContext(Dispatchers.IO) {
        require(runWithPoints.points.isNotEmpty()) { "A run with no GPS points cannot be exported" }
        val displayName = runWithPoints.run.exportDisplayName
            ?: fileName(runWithPoints.run.startedAtMillis, runWithPoints.run.id)
        val localFile = File.createTempFile("kompakt-fit-", ".fit", context.cacheDir)
        try {
            writeFitFile(localFile, runWithPoints)
            if (localFile.length() <= HEADER_SIZE) {
                throw IOException("FIT SDK produced an empty file")
            }
            exportToDocuments(localFile, displayName)
        } finally {
            localFile.delete()
        }
    }

    fun writeFitFile(output: File, data: RunWithPoints) {
        val run = data.run
        val points = data.points
        val laps = data.manualLaps.let {
            if (it.isEmpty()) SplitCalculator.calculate(points) else SplitCalculator.calculateManual(points, it)
        }
        val encoder = FileEncoder(output)
        val activityType = ActivityType.fromStored(run.activityType)
        try {
            val start = DateTime(Date(run.startedAtMillis))
            val end = DateTime(Date(run.finishedAtMillis ?: (points.lastOrNull()?.timestampMillis ?: run.startedAtMillis)))
            encoder.write(
                FileIdMesg().apply {
                    setType(com.garmin.fit.File.ACTIVITY)
                    setManufacturer(DEVELOPMENT_MANUFACTURER)
                    setProduct(PRODUCT_ID)
                    setSerialNumber(run.id)
                    setTimeCreated(start)
                    setProductName(PRODUCT_NAME)
                },
            )
            encoder.write(
                DeviceInfoMesg().apply {
                    setTimestamp(start)
                    setDeviceIndex(0.toShort())
                    setManufacturer(DEVELOPMENT_MANUFACTURER)
                    setProduct(PRODUCT_ID)
                    setSerialNumber(run.id)
                    setDeviceType(4.toShort())
                    setProductName(PRODUCT_NAME)
                },
            )

            points.forEach { point ->
                encoder.write(
                    RecordMesg().apply {
                        setTimestamp(DateTime(Date(point.timestampMillis)))
                        setPositionLat(point.latitude.toSemicircles())
                        setPositionLong(point.longitude.toSemicircles())
                        point.altitudeMeters?.let { setAltitude(it.toFloat()) }
                        setDistance(point.distanceMeters.toFloat())
                        point.speedMetersPerSecond?.let { setSpeed(it.toFloat()) }
                        point.heartRateBpm?.takeIf { it in 1..250 }?.let { setHeartRate(it.toShort()) }
                        point.cadenceRpm?.takeIf { it in 0..250 }?.let { setCadence(it.toShort()) }
                    },
                )
            }

            laps.forEachIndexed { index, split ->
                encoder.write(
                    LapMesg().apply {
                        setMessageIndex(index)
                        setTimestamp(DateTime(Date(split.endTimestampMillis)))
                        setStartTime(DateTime(Date(split.startTimestampMillis)))
                        setStartPositionLat(split.startLatitude.toSemicircles())
                        setStartPositionLong(split.startLongitude.toSemicircles())
                        setEndPositionLat(split.endLatitude.toSemicircles())
                        setEndPositionLong(split.endLongitude.toSemicircles())
                        setTotalElapsedTime(split.elapsedMillis / 1_000f)
                        setTotalTimerTime(split.movingMillis / 1_000f)
                        setTotalDistance(split.distanceMeters.toFloat())
                        val averageSpeed = if (split.movingMillis > 0) {
                            split.distanceMeters / (split.movingMillis / 1_000.0)
                        } else {
                            0.0
                        }
                        setAvgSpeed(averageSpeed.toFloat())
                        split.maxSpeedMetersPerSecond?.let { setMaxSpeed(it.toFloat()) }
                        split.averageHeartRate?.let { setAvgHeartRate(it.toShort()) }
                        split.maxHeartRate?.let { setMaxHeartRate(it.toShort()) }
                        split.averageCadence?.let { setAvgCadence(it.toShort()) }
                        split.maxCadence?.let { setMaxCadence(it.toShort()) }
                        setSport(activityType.fitSport)
                        setSubSport(activityType.fitSubSport)
                    },
                )
            }

            encoder.write(
                SessionMesg().apply {
                    setTimestamp(end)
                    setStartTime(start)
                    points.firstOrNull()?.let {
                        setStartPositionLat(it.latitude.toSemicircles())
                        setStartPositionLong(it.longitude.toSemicircles())
                    }
                    points.lastOrNull()?.let {
                        setEndPositionLat(it.latitude.toSemicircles())
                        setEndPositionLong(it.longitude.toSemicircles())
                    }
                    setSport(activityType.fitSport)
                    setSubSport(activityType.fitSubSport)
                    setTotalElapsedTime(run.elapsedMillis / 1_000f)
                    setTotalTimerTime(run.movingMillis / 1_000f)
                    setTotalMovingTime(run.movingMillis / 1_000f)
                    setTotalDistance(run.distanceMeters.toFloat())
                    setTotalAscent(run.ascentMeters.roundToInt())
                    setTotalDescent(run.descentMeters.roundToInt())
                    if (run.movingMillis > 0) {
                        setAvgSpeed((run.distanceMeters / (run.movingMillis / 1_000.0)).toFloat())
                    }
                    points.mapNotNull { it.speedMetersPerSecond }.maxOrNull()?.let { setMaxSpeed(it.toFloat()) }
                    run.averageHeartRate?.let { setAvgHeartRate(it.toShort()) }
                    run.maxHeartRate?.let { setMaxHeartRate(it.toShort()) }
                    run.averageCadence?.let { setAvgCadence(it.toShort()) }
                    points.mapNotNull { it.cadenceRpm }.maxOrNull()?.let { setMaxCadence(it.toShort()) }
                    setNumLaps(laps.size)
                    setFirstLapIndex(0)
                },
            )
        } finally {
            encoder.close()
        }
    }

    private fun exportToDocuments(file: File, displayName: String): FitExportResult {
        val selectedUri = AppPreferences(context).fitFolderUri
        if (selectedUri != null) {
            val folder = DocumentFile.fromTreeUri(context, selectedUri)
                ?: throw IOException("The selected FIT folder is unavailable")
            if (!folder.canWrite()) throw IOException("The selected FIT folder is not writable")
            val existing = folder.findFile(displayName)
            val target = existing ?: folder.createFile("application/octet-stream", displayName)
                ?: throw IOException("Could not create the FIT file in the selected folder")
            if (existing != null) {
                val backupFolder = folder.findFile("KompaktFit Re-export Backup")
                    ?: folder.createDirectory("KompaktFit Re-export Backup")
                if (backupFolder != null && backupFolder.findFile(displayName) == null) {
                    val previous = context.contentResolver.openInputStream(existing.uri)?.use { it.readBytes() }
                    if (previous != null) {
                        backupFolder.createFile("application/octet-stream", displayName)?.let { copy ->
                            context.contentResolver.openOutputStream(copy.uri, "w")?.use { it.write(previous) }
                        }
                    }
                }
            }
            context.contentResolver.openOutputStream(target.uri, "wt")?.use { output ->
                file.inputStream().use { it.copyTo(output) }
                output.flush()
            } ?: throw IOException("Could not open the selected FIT file")
            return FitExportResult(displayName, target.uri)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/KompaktFit")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val existingUri = resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(displayName, "${Environment.DIRECTORY_DOCUMENTS}/KompaktFit/"),
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                android.content.ContentUris.withAppendedId(
                    collection,
                    cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)),
                )
            } else {
                null
            }
        }
        val inserted = existingUri == null
        val uri = existingUri ?: resolver.insert(collection, values)
            ?: throw IOException("The device did not provide a Documents export location")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
                output.flush()
            } ?: throw IOException("Could not open the export file")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
            return FitExportResult(displayName, uri)
        } catch (exception: Exception) {
            if (inserted) {
                resolver.delete(uri, null, null)
            }
            throw exception
        }
    }

    private fun fileName(startedAtMillis: Long, runId: Long): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(startedAtMillis))
        return "KompaktFit_${timestamp}_run_$runId.fit"
    }

    private fun Double.toSemicircles(): Int = (this * SEMICIRCLES_PER_DEGREE).roundToInt()

    private companion object {
        const val SEMICIRCLES_PER_DEGREE = 11_930_464.711
        const val DEVELOPMENT_MANUFACTURER = 255
        const val PRODUCT_ID = 1
        const val PRODUCT_NAME = "KompaktFit"
        const val HEADER_SIZE = 14L
    }
}
