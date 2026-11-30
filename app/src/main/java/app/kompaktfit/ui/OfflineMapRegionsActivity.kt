package app.kompaktfit.ui

import android.app.AlertDialog
import android.os.Bundle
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
import app.kompaktfit.data.OfflineMapRegionEntity
import app.kompaktfit.domain.OfflineMapRegions
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.MapView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OfflineMapRegionsActivity : AppCompatActivity() {
    private val app by lazy { application as KompaktFitApplication }
    private lateinit var map: MapView
    private lateinit var cacheManager: CacheManager
    private lateinit var emptyView: TextView
    private lateinit var adapter: OfflineMapRegionAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_offline_map_regions)
        map = findViewById(R.id.offlineMapRegionCache)
        MapAppearance.configure(map, interactive = false)
        cacheManager = CacheManager(map)
        emptyView = findViewById(R.id.offlineMapRegionsEmpty)
        adapter = OfflineMapRegionAdapter(
            onRefresh = { startActivity(OfflineMapActivity.refreshIntent(this, it)) },
            onDelete = ::confirmDelete,
        )
        findViewById<RecyclerView>(R.id.offlineMapRegionsList).apply {
            layoutManager = LinearLayoutManager(this@OfflineMapRegionsActivity)
            this.adapter = this@OfflineMapRegionsActivity.adapter
        }
        findViewById<Button>(R.id.addOfflineMapRegion).setOnClickListener { finish() }
        lifecycleScope.launch {
            app.database.offlineMapDao().regions().collectLatest { regions ->
                emptyView.visibility = if (regions.isEmpty()) View.VISIBLE else View.GONE
                adapter.submit(regions)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
    }

    override fun onPause() {
        map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        map.onDetach()
        super.onDestroy()
    }

    private fun confirmDelete(region: OfflineMapRegionEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_offline_region)
            .setMessage(getString(R.string.delete_offline_region_message, region.name))
            .setPositiveButton(R.string.delete) { _, _ -> deleteRegion(region) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteRegion(region: OfflineMapRegionEntity) {
        lifecycleScope.launch {
            val regions = app.database.offlineMapDao().all()
            val hasOverlap = OfflineMapRegions.overlaps(region, regions)
            app.database.offlineMapDao().delete(region)
            if (hasOverlap) {
                showToast(getString(R.string.offline_region_deleted_shared_tiles))
            } else {
                cacheManager.cleanAreaAsync(
                    this@OfflineMapRegionsActivity,
                    BoundingBox(
                        region.north,
                        region.east,
                        region.south,
                        region.west,
                    ),
                    region.zoomMin,
                    region.zoomMax,
                )
                showToast(getString(R.string.offline_region_deleted))
            }
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}

private class OfflineMapRegionAdapter(
    private val onRefresh: (OfflineMapRegionEntity) -> Unit,
    private val onDelete: (OfflineMapRegionEntity) -> Unit,
) : RecyclerView.Adapter<OfflineMapRegionAdapter.RegionViewHolder>() {
    private var regions: List<OfflineMapRegionEntity> = emptyList()
    private val dateFormat = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())

    fun submit(value: List<OfflineMapRegionEntity>) {
        regions = value
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RegionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_offline_map_region, parent, false)
        return RegionViewHolder(view)
    }

    override fun onBindViewHolder(holder: RegionViewHolder, position: Int) {
        holder.bind(regions[position])
    }

    override fun getItemCount(): Int = regions.size

    inner class RegionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val name: TextView = view.findViewById(R.id.offlineRegionName)
        private val details: TextView = view.findViewById(R.id.offlineRegionDetails)
        private val refresh: Button = view.findViewById(R.id.offlineRegionRefresh)
        private val delete: Button = view.findViewById(R.id.offlineRegionDelete)

        fun bind(region: OfflineMapRegionEntity) {
            name.text = region.name
            details.text = itemView.context.getString(
                R.string.offline_region_details,
                region.tileCount,
                region.zoomMin,
                region.zoomMax,
                dateFormat.format(Date(region.refreshedAtMillis)),
            )
            refresh.setOnClickListener { onRefresh(region) }
            delete.setOnClickListener { onDelete(region) }
        }
    }
}
