package cn.busradar.app.ui

import android.Manifest
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.FavStop
import cn.busradar.app.data.LatLng
import cn.busradar.app.data.LineAtStop
import cn.busradar.app.data.NearStop
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.FragmentNearbyBinding
import cn.busradar.app.util.Fmt
import cn.busradar.app.util.LocationHelper
import kotlinx.coroutines.launch

class NearbyFragment : Fragment(R.layout.fragment_nearby), Refreshable {

    private var binding: FragmentNearbyBinding? = null
    private val adapter = StopAdapter()
    private var loading = false
    private var lastCityId = ""
    private var cityChecked = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            load()
            handler.postDelayed(this, Repo.refreshSeconds * 1000L)
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { load() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentNearbyBinding.bind(view)
        binding = b
        b.rvStops.layoutManager = LinearLayoutManager(requireContext())
        b.rvStops.adapter = adapter
        b.swipeRefresh.setColorSchemeResources(R.color.primary)
        b.swipeRefresh.setOnRefreshListener { load(fromUser = true) }
        b.tvEmpty.visibility = View.VISIBLE
        lastCityId = Repo.cityId
    }

    override fun onResume() {
        super.onResume()
        if (binding == null) return
        if (!LocationHelper(requireContext()).hasPermission()) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
        if (isHidden) return
        load()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, Repo.refreshSeconds * 1000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            handler.removeCallbacks(ticker)
        } else {
            load()
            handler.postDelayed(ticker, Repo.refreshSeconds * 1000L)
        }
    }

    override fun refreshNow() {
        load(fromUser = true)
    }

    private suspend fun resolveLocation(): LatLng {
        if (!Repo.useCityCenter) {
            val loc = LocationHelper(requireContext()).current()
            if (loc != null) return loc
            if (Repo.lastLat != 0.0 && Repo.lastLng != 0.0) return LatLng(Repo.lastLat, Repo.lastLng)
        }
        return Repo.cityCenter()
    }

    private fun load(fromUser: Boolean = false) {
        val b = binding ?: return
        if (loading) return
        if (lastCityId != Repo.cityId) {
            lastCityId = Repo.cityId
            adapter.submit(emptyList())
        }
        loading = true
        if (fromUser) b.swipeRefresh.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val loc = resolveLocation()
                Repo.saveLocation(loc.lat, loc.lng)
                if (!Repo.cityManual && !Repo.cityDetected && !cityChecked) {
                    cityChecked = true
                    val detected = runCatching { Repo.detectCity(loc.lat, loc.lng) }.getOrNull()
                    if (detected != null) {
                        lastCityId = Repo.cityId
                        adapter.submit(emptyList())
                        (activity as? MainActivity)?.updateCityLabel()
                    }
                }
                val stops = Repo.nearby(loc.lat, loc.lng)
                adapter.submit(stops)
                b.tvEmpty.visibility = if (stops.isEmpty()) View.VISIBLE else View.GONE
                b.tvEmpty.text = "附近没有查到公交站点\n可以在设置里切换城市后重试"
            } catch (e: Exception) {
                b.tvEmpty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
                b.tvEmpty.text = "加载失败：${e.message}\n下拉可重试"
            } finally {
                loading = false
                b.swipeRefresh.isRefreshing = false
            }
        }
    }

    private inner class StopAdapter : RecyclerView.Adapter<StopVH>() {
        private val items = ArrayList<NearStop>()

        fun submit(list: List<NearStop>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StopVH =
            StopVH(LayoutInflater.from(parent.context).inflate(R.layout.item_nearby_stop, parent, false))

        override fun onBindViewHolder(holder: StopVH, position: Int) = holder.bind(items[position])
    }

    private inner class StopVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvStopName: TextView = view.findViewById(R.id.tvStopName)
        private val tvDistance: TextView = view.findViewById(R.id.tvDistance)
        private val btnStar: ImageView = view.findViewById(R.id.btnStar)
        private val linesContainer: LinearLayout = view.findViewById(R.id.linesContainer)
        private val tvMore: TextView = view.findViewById(R.id.tvMore)
        private val ctx = view.context

        fun bind(stop: NearStop) {
            tvStopName.text = stop.sn
            tvDistance.text = Fmt.distance(stop.distance)
            tvDistance.visibility = if (stop.distance > 0) View.VISIBLE else View.GONE

            linesContainer.removeAllViews()
            val shown = stop.lines.take(4)
            if (shown.isEmpty()) {
                val tv = TextView(ctx).apply {
                    text = "该站暂无实时线路上报"
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
                    textSize = 12f
                    setPadding(0, dp(10), 0, dp(10))
                }
                linesContainer.addView(tv)
            }
            shown.forEach { line ->
                val row = LayoutInflater.from(ctx).inflate(R.layout.item_line_row, linesContainer, false)
                LineRow.bind(row, line) { openLine(line) }
                linesContainer.addView(row)
            }
            if (stop.lines.size > shown.size) {
                tvMore.visibility = View.VISIBLE
                tvMore.text = "查看全部 ${stop.lines.size} 条线路 ›"
                tvMore.setOnClickListener { openStop(stop) }
            } else {
                tvMore.visibility = View.GONE
            }

            renderStar(stop.physicalStId)
            btnStar.setOnClickListener {
                val added = Repo.toggleFavStop(
                    FavStop(stop.physicalStId, stop.namesakeStId, stop.sId, stop.sn, Repo.cityId),
                )
                renderStar(stop.physicalStId)
                Toast.makeText(ctx, if (added) "已收藏该站点" else "已取消收藏", Toast.LENGTH_SHORT).show()
            }

            itemView.setOnClickListener { openStop(stop) }
        }

        private fun renderStar(physicalStId: String) {
            val fav = Repo.isFavStop(physicalStId)
            btnStar.setImageResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_outline)
            btnStar.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(ctx, if (fav) R.color.accent else R.color.text_tertiary),
            )
        }

        private fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

        private fun openStop(stop: NearStop) {
            Nav.stop(
                ctx,
                stop.physicalStId,
                stop.namesakeStId,
                stop.sId,
                stop.sn,
                Repo.lastLat,
                Repo.lastLng,
            )
        }

        private fun openLine(line: LineAtStop) {
            Nav.line(ctx, line.lineId, line.name)
        }
    }
}
