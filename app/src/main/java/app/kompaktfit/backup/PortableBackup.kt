package app.kompaktfit.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.kompaktfit.data.AppDatabase
import app.kompaktfit.data.ManualLapEntity
import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.RunWithPoints
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.data.AppPreferences
import app.kompaktfit.data.BackupSettings
import androidx.room.withTransaction
import androidx.documentfile.provider.DocumentFile
import com.google.gson.GsonBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupManifest(
    val format: String = "KompaktFitBackup",
    val version: Int = 1,
    val createdAtMillis: Long,
    val activityCount: Int,
    val pointCount: Int,
    val lapCount: Int,
)

data class ActivityBackup(
    val run: RunEntity,
    val points: List<TrackPointEntity>,
    val laps: List<ManualLapEntity>,
)

data class BackupHistory(
    val activities: List<ActivityBackup>,
    val settings: BackupSettings?,
)

data class BackupExportResult(
    val uri: Uri,
    val displayName: String,
    val activityCount: Int,
    val pointCount: Int,
)

data class BackupRestoreResult(
    val restored: Int,
    val skipped: Int,
    val activityCount: Int,
)

class PortableBackup(
    private val context: Context,
    private val database: AppDatabase,
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    suspend fun export(): BackupExportResult = withContext(Dispatchers.IO) {
        val runs = database.runDao().completedRuns()
        if (runs.isEmpty()) throw IllegalStateException("There are no completed activities to back up")
        val activities = runs.mapNotNull { database.runDao().runWithPoints(it.id) }.map {
            ActivityBackup(it.run, it.points, it.manualLaps)
        }
        val pointCount = activities.sumOf { it.points.size }
        val manifest = BackupManifest(
            createdAtMillis = System.currentTimeMillis(),
            activityCount = activities.size,
            pointCount = pointCount,
            lapCount = activities.sumOf { it.laps.size },
        )
        val history = BackupHistory(activities, AppPreferences(context).snapshot())
        val displayName = "KompaktFit_backup_${
            SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(manifest.createdAtMillis))
        }.zip"
        val selectedUri = AppPreferences(context).fitFolderUri
        if (selectedUri != null) {
            val root = DocumentFile.fromTreeUri(context, selectedUri)
                ?: throw IOException("The selected FIT folder is unavailable")
            val backups = root.findFile(BACKUP_DIRECTORY)
                ?: root.createDirectory(BACKUP_DIRECTORY)
                ?: throw IOException("Could not create the Backups folder")
            val document = backups.createFile("application/zip", displayName)
                ?: throw IOException("Could not create the backup file")
            context.contentResolver.openOutputStream(document.uri, "wt")?.use { output ->
                ZipOutputStream(output).use { zip ->
                    writeEntry(zip, MANIFEST_ENTRY, gson.toJson(manifest).toByteArray())
                    writeEntry(zip, HISTORY_ENTRY, gson.toJson(history).toByteArray())
                }
            } ?: throw IOException("Could not open the backup file")
            return@withContext BackupExportResult(document.uri, displayName, activities.size, pointCount)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOCUMENTS}/KompaktFit/Backups",
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Could not create the backup in Documents")
        var completed = false
        try {
            resolver.openOutputStream(uri)?.use { output ->
                ZipOutputStream(output).use { zip ->
                    writeEntry(zip, MANIFEST_ENTRY, gson.toJson(manifest).toByteArray())
                    writeEntry(zip, HISTORY_ENTRY, gson.toJson(history).toByteArray())
                }
            } ?: throw IOException("Could not open the backup file")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
            completed = true
            BackupExportResult(uri, displayName, activities.size, pointCount)
        } finally {
            if (!completed) resolver.delete(uri, null, null)
        }
    }

    suspend fun restore(uri: Uri): BackupRestoreResult = withContext(Dispatchers.IO) {
        val files = context.contentResolver.openInputStream(uri)?.use(::readArchive)
            ?: throw IOException("Could not open the selected backup")
        val manifest = gson.fromJson(files[MANIFEST_ENTRY], BackupManifest::class.java)
            ?: throw IOException("Backup manifest is missing")
        val history = gson.fromJson(files[HISTORY_ENTRY], BackupHistory::class.java)
            ?: throw IOException("Backup history is missing")
        validate(manifest, history)
        val restored = database.withTransaction {
            var count = 0
            history.activities.forEach { archived ->
                if (database.runDao().runAtStartTime(archived.run.startedAtMillis) != null) {
                    return@forEach
                }
                val runId = database.runDao().insertRun(archived.run.copy(id = 0))
                archived.points.forEach { database.runDao().insertPoint(it.copy(runId = runId)) }
                archived.laps.forEach { database.runDao().insertManualLap(it.copy(runId = runId)) }
                count++
            }
            count
        }
        val settings = history.settings
            ?: throw IOException("Backup settings are missing")
        AppPreferences(context).restore(settings)
        BackupRestoreResult(restored, history.activities.size - restored, history.activities.size)
    }

    private fun readArchive(input: InputStream): Map<String, String> {
        val values = mutableMapOf<String, String>()
        var totalBytes = 0L
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && (entry.name == MANIFEST_ENTRY || entry.name == HISTORY_ENTRY)) {
                    val bytes = zip.readBytesLimited(MAX_ENTRY_BYTES - totalBytes)
                    totalBytes += bytes.size
                    values[entry.name] = bytes.toString(Charsets.UTF_8)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return values
    }

    internal fun validate(manifest: BackupManifest, history: BackupHistory) {
        require(manifest.format == FORMAT) { "This is not a KompaktFit backup" }
        require(manifest.version == VERSION) { "Unsupported backup version ${manifest.version}" }
        require(history.activities.size == manifest.activityCount) { "Backup activity count is invalid" }
        require(history.activities.sumOf { it.points.size } == manifest.pointCount) {
            "Backup point count is invalid"
        }
        require(history.activities.sumOf { it.laps.size } == manifest.lapCount) {
            "Backup lap count is invalid"
        }
        require(history.activities.all {
            it.run.state == "FINISHED" &&
                it.run.startedAtMillis > 0 &&
                it.run.finishedAtMillis?.let { end -> end >= it.run.startedAtMillis } == true
        }) { "Backup contains an invalid activity" }
        require(history.activities.all { it.points.isNotEmpty() }) {
            "Backup contains an activity without GPS points"
        }
        require(history.settings != null) { "Backup settings are missing" }
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, value: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(value)
        zip.closeEntry()
    }

    private fun ZipInputStream.readBytesLimited(maximum: Long): ByteArray {
        require(maximum > 0) { "Backup is too large" }
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var remaining = maximum
        while (remaining > 0) {
            val read = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
        require(remaining > 0) { "Backup entry exceeds the size limit" }
        return output.toByteArray()
    }

    companion object {
        private const val FORMAT = "KompaktFitBackup"
        private const val VERSION = 1
        private const val MANIFEST_ENTRY = "manifest.json"
        private const val HISTORY_ENTRY = "history.json"
        private const val MAX_ENTRY_BYTES = 64L * 1024L * 1024L
        private const val BACKUP_DIRECTORY = "Backups"
    }
}
