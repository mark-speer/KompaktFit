package app.kompaktfit.fit

import android.content.ContentUris
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import app.kompaktfit.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.kompaktfit.data.AppPreferences

data class RestoreResult(
    val restored: Int,
    val skipped: Int,
    val failed: Int,
    val discovered: Int,
)

class FitHistoryRestorer(
    private val context: Context,
    private val database: AppDatabase,
) {
    suspend fun restore(): RestoreResult = withContext(Dispatchers.IO) {
        val selectedFolder = AppPreferences(context).fitFolderUri
        if (selectedFolder != null) {
            return@withContext restoreSelectedTree(selectedFolder)
        }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val reader = FitArchiveReader()
        var restored = 0
        var skipped = 0
        var failed = 0
        var discovered = 0
        context.contentResolver.query(
            collection,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
            ),
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("%.fit"),
            "${MediaStore.MediaColumns.DATE_ADDED} ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            while (cursor.moveToNext()) {
                val displayName = cursor.getString(nameColumn)
                val path = cursor.getString(pathColumn)
                val normalizedPath = path.replace('\\', '/').trimEnd('/').lowercase()
                val recognizedFolder = normalizedPath ==
                    "${Environment.DIRECTORY_DOCUMENTS}/KompaktFit".lowercase()
                val recognizedName = displayName.startsWith("KompaktFit", ignoreCase = true)
                if (!recognizedFolder && !recognizedName) {
                    continue
                }
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                discovered++
                try {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Could not read $displayName")
                    val imported = stream.use { reader.read(it, displayName) }
                    if (imported == null) {
                        skipped++
                        continue
                    }
                    if (database.runDao().runAtStartTime(imported.run.startedAtMillis) != null) {
                        skipped++
                        continue
                    }
                    database.runDao().restoreRun(imported.run, imported.points)
                    restored++
                } catch (_: Exception) {
                    failed++
                }
            }
        }
        RestoreResult(restored, skipped, failed, discovered)
    }

    private suspend fun restoreSelectedTree(folderUri: Uri): RestoreResult {
        val folder = DocumentFile.fromTreeUri(context, folderUri)
            ?: return RestoreResult(0, 0, 1, 0)
        val files = folder.listFiles().filter { it.isFile && it.name?.endsWith(".fit", true) == true }
        val reader = FitArchiveReader()
        var restored = 0
        var skipped = 0
        var failed = 0
        files.forEach { file ->
            try {
                val stream = context.contentResolver.openInputStream(file.uri)
                    ?: throw IOException("Could not read ${file.name}")
                val imported = stream.use { reader.read(it, file.name ?: "activity.fit") }
                    ?: throw IOException("${file.name} is not a valid activity FIT")
                if (database.runDao().runAtStartTime(imported.run.startedAtMillis) != null) {
                    skipped++
                } else {
                    database.runDao().restoreRun(imported.run, imported.points)
                    restored++
                }
            } catch (_: Exception) {
                failed++
            }
        }
        return RestoreResult(restored, skipped, failed, files.size)
    }

    suspend fun restore(uris: List<Uri>): RestoreResult = withContext(Dispatchers.IO) {
        val reader = FitArchiveReader()
        var restored = 0
        var skipped = 0
        var failed = 0
        uris.forEach { uri ->
            try {
                val name = context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else "selected.fit"
                } ?: "selected.fit"
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not read $name")
                val imported = stream.use { reader.read(it, name) }
                    ?: throw IOException("$name is not a supported KompaktFit activity")
                if (database.runDao().runAtStartTime(imported.run.startedAtMillis) != null) {
                    skipped++
                } else {
                    database.runDao().restoreRun(imported.run, imported.points)
                    restored++
                }
            } catch (_: Exception) {
                failed++
            }
        }
        RestoreResult(restored, skipped, failed, uris.size)
    }
}
