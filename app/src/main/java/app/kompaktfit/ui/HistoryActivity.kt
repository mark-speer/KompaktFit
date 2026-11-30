package app.kompaktfit.ui

import android.app.AlertDialog
import android.content.ContentResolver
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.data.RunEntity
import app.kompaktfit.domain.RunMath
import app.kompaktfit.fit.FitExporter
import app.kompaktfit.domain.ActivityType
import app.kompaktfit.fit.FitHistoryRestorer
import app.kompaktfit.backup.PortableBackup
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.documentfile.provider.DocumentFile

class HistoryActivity : AppCompatActivity() {
    private val app by lazy { application as KompaktFitApplication }
    private val restoreBackup = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) restorePortableBackup(uri)
    }
    private val selectLegacyFits = registerForActivityResult(OpenMultipleDocumentsAt()) { uris ->
        if (uris.isNotEmpty()) {
            lifecycleScope.launch {
                val result = FitHistoryRestorer(this@HistoryActivity, app.database).restore(uris)
                showToast(
                    getString(
                        R.string.restore_result,
                        result.restored,
                        result.skipped,
                        result.failed,
                        result.discovered,
                    ),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        val list = findViewById<RecyclerView>(R.id.historyList)
        val empty = findViewById<TextView>(R.id.emptyHistory)
        findViewById<Button>(R.id.fitManagementButton).setOnClickListener { showFitManagement() }
        findViewById<Button>(R.id.createBackupButton).setOnClickListener { createPortableBackup() }
        findViewById<Button>(R.id.restoreBackupButton).setOnClickListener {
            restoreBackup.launch(arrayOf("application/zip", "application/octet-stream"))
        }

        list.layoutManager = LinearLayoutManager(this)
        val adapter = RunAdapter(
            metricUnits = app.preferences.metricUnits,
            scope = lifecycleScope,
            loadPreview = { runId -> app.database.runDao().previewPoints(runId) },
            onShow = ::showDetails,
            onExport = ::exportRun,
            onDelete = ::confirmDelete,
        )
        list.adapter = adapter
        lifecycleScope.launch {
            app.database.runDao().finishedRuns().collectLatest { runs ->
                adapter.submit(runs)
                empty.visibility = if (runs.isEmpty()) View.VISIBLE else View.GONE
                list.visibility = if (runs.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun showFitManagement() {
        val actions = arrayOf(
            getString(R.string.restore_history),
            getString(R.string.select_fit_files),
            getString(R.string.rebuild_fit_files),
            getString(R.string.export_all_fit),
            getString(R.string.storage_health),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.fit_file_management)
            .setItems(actions) { _, index ->
                when (index) {
                    0 -> restoreFitHistory()
                    1 -> selectLegacyFits.launch(
                        arrayOf("application/octet-stream", "application/fit", "*/*") to
                            app.preferences.fitFolderUri,
                    )
                    2 -> rebuildFitFiles()
                    3 -> exportAllFit()
                    4 -> showStorageHealth()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exportAllFit() {
        lifecycleScope.launch {
            try {
                val runs = withContext(Dispatchers.IO) {
                    app.database.runDao().completedRuns().mapNotNull {
                        app.database.runDao().runWithPoints(it.id)
                    }
                }
                var exported = 0
                for (data in runs) {
                    withContext(Dispatchers.IO) { FitExporter(this@HistoryActivity).export(data) }
                    exported++
                }
                showToast(getString(R.string.fit_bulk_exported, exported))
            } catch (exception: Exception) {
                showToast(getString(R.string.export_failed, exception.message ?: "unknown error"))
            }
        }
    }

    private fun showStorageHealth() {
        lifecycleScope.launch(Dispatchers.IO) {
            val selected = app.preferences.fitFolderUri
            val folder = selected?.let { DocumentFile.fromTreeUri(this@HistoryActivity, it) }
            val writable = folder?.canWrite() == true || selected == null
            val readable = folder?.canRead() == true || selected == null
            val fitCount = folder?.listFiles()?.count {
                it.name?.endsWith(".fit", ignoreCase = true) == true
            } ?: FitHistoryRestorer(this@HistoryActivity, app.database).discoverCount()
            withContext(Dispatchers.Main) {
                showToast(
                    getString(
                        R.string.storage_health_result,
                        if (readable) getString(R.string.yes) else getString(R.string.no),
                        if (writable) getString(R.string.yes) else getString(R.string.no),
                        fitCount,
                    ),
                )
            }
        }
    }

    private fun createPortableBackup() {
        lifecycleScope.launch {
            try {
                val result = PortableBackup(this@HistoryActivity, app.database).export()
                showToast(
                    getString(
                        R.string.backup_created,
                        result.activityCount,
                        result.pointCount,
                        result.displayName,
                    ),
                )
            } catch (exception: Exception) {
                showToast(getString(R.string.backup_failed, exception.message ?: "unknown error"))
            }
        }
    }

    private fun rebuildFitFiles() {
        AlertDialog.Builder(this)
            .setTitle(R.string.rebuild_fit_files)
            .setMessage(R.string.rebuild_fit_explanation)
            .setPositiveButton(R.string.rebuild_fit_files) { _, _ ->
                lifecycleScope.launch {
                    try {
                        val runs = withContext(Dispatchers.IO) {
                            app.database.runDao().completedRuns().mapNotNull {
                                app.database.runDao().runWithPoints(it.id)
                            }
                        }
                        var rebuilt = 0
                        for (data in runs) {
                            withContext(Dispatchers.IO) {
                                FitExporter(this@HistoryActivity).export(data)
                            }
                            rebuilt++
                        }
                        showToast(getString(R.string.fit_files_rebuilt, rebuilt))
                    } catch (exception: Exception) {
                        showToast(getString(R.string.export_failed, exception.message ?: "unknown error"))
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun restorePortableBackup(uri: android.net.Uri) {
        lifecycleScope.launch {
            try {
                val result = PortableBackup(this@HistoryActivity, app.database).restore(uri)
                showToast(
                    getString(
                        R.string.backup_restored,
                        result.restored,
                        result.skipped,
                        result.activityCount,
                    ),
                )
            } catch (exception: Exception) {
                showToast(getString(R.string.backup_failed, exception.message ?: "unknown error"))
            }
        }
    }

    private fun restoreFitHistory(confirm: Boolean = true) {
        val action: () -> Unit = {
            lifecycleScope.launch {
                val result = FitHistoryRestorer(this@HistoryActivity, app.database).restore()
                if (confirm || result.restored > 0 || result.failed > 0) {
                    showToast(
                        getString(
                            R.string.restore_result,
                            result.restored,
                            result.skipped,
                            result.failed,
                            result.discovered,
                        ),
                    )
                }
            }
        }
        if (!confirm) {
            action()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.restore_history)
            .setMessage(R.string.restore_explanation)
            .setPositiveButton(R.string.restore_history) { _, _ -> action() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showDetails(run: RunEntity) {
        startActivity(RunDetailsActivity.intent(this, run.id))
    }

    private fun exportRun(run: RunEntity) {
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { app.database.runDao().runWithPoints(run.id) }
                    ?: throw IllegalStateException("Run was not found")
                val result = FitExporter(this@HistoryActivity).export(data)
                withContext(Dispatchers.IO) {
                    app.database.runDao().updateRun(run.copy(exportDisplayName = result.displayName))
                }
                showToast(getString(R.string.export_success) + " " + getString(R.string.fit_folder))
            } catch (exception: Exception) {
                showToast(getString(R.string.export_failed, exception.message ?: "unknown error"))
            }
        }
    }

    private fun confirmDelete(run: RunEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_run_title)
            .setMessage(R.string.delete_run_message)
            .setPositiveButton(R.string.delete) { _, _ -> deleteRun(run) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteRun(run: RunEntity) {
        lifecycleScope.launch(Dispatchers.IO) {
            app.database.runDao().deleteRun(run)
            withContext(Dispatchers.Main) { showToast(getString(R.string.run_deleted)) }
        }
    }

    private fun summary(run: RunEntity, unitMeters: Double, unitName: String): String {
        val pace = RunMath.formatPace(
            if (run.distanceMeters > 0) {
                (run.movingMillis / 1_000.0) / (run.distanceMeters / unitMeters)
            } else {
                null
            },
        )
        return "%.2f %s · %s · %s /%s".format(
            run.distanceMeters / unitMeters,
            unitName,
            RunMath.formatDuration(run.elapsedMillis),
            pace,
            unitName,
        )
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}

class RunAdapter(
    private val metricUnits: Boolean,
    private val scope: CoroutineScope,
    private val loadPreview: suspend (Long) -> List<app.kompaktfit.data.TrackPointEntity>,
    private val onShow: (RunEntity) -> Unit,
    private val onExport: (RunEntity) -> Unit,
    private val onDelete: (RunEntity) -> Unit,
) : RecyclerView.Adapter<RunAdapter.RunViewHolder>() {
    private var runs: List<RunEntity> = emptyList()

    fun submit(newRuns: List<RunEntity>) {
        runs = newRuns
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RunViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_run, parent, false)
        return RunViewHolder(view)
    }

    override fun getItemCount(): Int = runs.size

    override fun onBindViewHolder(holder: RunViewHolder, position: Int) {
        val run = runs[position]
        val dateFormat = SimpleDateFormat("EEE, MMM d · HH:mm", Locale.getDefault())
        val label = run.name?.takeIf { it.isNotBlank() }
            ?: ActivityType.fromStored(run.activityType).displayName
        holder.date.text = "$label · " +
            dateFormat.format(Date(run.startedAtMillis))
        val unit = if (metricUnits) 1_000.0 else 1_609.344
        val name = if (metricUnits) "km" else "mi"
        val pace = RunMath.formatPace(
            if (run.distanceMeters > 0) {
                (run.movingMillis / 1_000.0) / (run.distanceMeters / unit)
            } else {
                null
            },
        )
        holder.summary.text = "%.2f %s · %s · %s /%s".format(
            run.distanceMeters / unit,
            name,
            RunMath.formatDuration(run.elapsedMillis),
            pace,
            name,
        )
        holder.sensors.text = "HR: ${run.averageHeartRate ?: "—"} · CAD: ${run.averageCadence ?: "—"}"
        holder.route.tag = run.id
        holder.route.setPoints(emptyList())
        scope.launch(Dispatchers.IO) {
            val points = loadPreview(run.id)
            withContext(Dispatchers.Main) {
                if (holder.route.tag == run.id) holder.route.setPoints(points)
            }
        }
        holder.itemView.setOnClickListener { onShow(run) }
        holder.export.setOnClickListener { onExport(run) }
        holder.delete.setOnClickListener { onDelete(run) }
    }

    class RunViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val date: TextView = view.findViewById(R.id.runDate)
        val summary: TextView = view.findViewById(R.id.runSummary)
        val sensors: TextView = view.findViewById(R.id.runSensors)
        val export: Button = view.findViewById(R.id.runExport)
        val delete: Button = view.findViewById(R.id.runDelete)
        val route: RoutePreviewView = view.findViewById(R.id.runMapPreview)
    }
}
