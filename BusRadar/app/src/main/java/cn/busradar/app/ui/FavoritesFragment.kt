package cn.busradar.app.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.LineDetail
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.FragmentFavoritesBinding
import cn.busradar.app.util.Fmt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

class FavoritesFragment : Fragment(R.layout.fragment_favorites), Refreshable {

    private var binding: FragmentFavoritesBinding? = null
    private val adapter = FavAdapter()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentFavoritesBinding.bind(view)
        binding = b
        b.rvFav.layoutManager = LinearLayoutManager(requireContext())
        b.rvFav.adapter = adapter
        b.swipeRefresh.setColorSchemeResources(R.color.primary)
        b.swipeRefresh.setOnRefreshListener { load() }
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden) load()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) load()
    }

    override fun refreshNow() = load()

    private fun load() {
        val b = binding ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val favLines = Repo.favLines()
            val favStops = Repo.favStops()
            val rows = ArrayList<Row>()

            val lineDetails = favLines.take(12).map { fav ->
                async {
                    fav to runCatching {
                        Repo.lineDetail(fav.lineId, null, null, fav.cityId)
                    }.getOrNull()
                }
            }.awaitAll()

            lineDetails.forEach { (fav, detail) ->
                rows.add(
                    Row(
                        type = "线路",
                        title = fav.name,
                        sub = detail?.info?.let {
                            listOf(it.startSn, it.endSn).filter { s -> s.isNotEmpty() }.joinToString(" → ")
                        }?.ifEmpty { fav.dirText } ?: fav.dirText,
                        realtime = buildLineRealtime(detail),
                        lineId = fav.lineId,
                        physicalStId = null,
                        cityId = fav.cityId,
                    ),
                )
            }

            val stopDetails = favStops.take(12).map { fav ->
                async {
                    fav to runCatching {
                        Repo.stopDetail(fav.cityId, fav.physicalStId, fav.namesakeStId)
                    }.getOrNull()
                }
            }.awaitAll()

            stopDetails.forEach { (fav, stations) ->
                val lines = stations?.flatMap { it.lines }.orEmpty()
                val best = lines.mapNotNull { it.bestBus()?.travelTime }.filter { it > 0 }.minOrNull()
                rows.add(
                    Row(
                        type = "站点",
                        title = fav.name,
                        sub = if (lines.isEmpty()) "暂无经过线路" else "${lines.size} 条线路经过",
                        realtime = if (best != null) "最快 ${Fmt.eta(best)}到站" else "暂无实时车辆",
                        lineId = null,
                        physicalStId = fav.physicalStId,
                        cityId = fav.cityId,
                        sId = fav.sId,
                    ),
                )
            }

            adapter.submit(rows)
            b.tvEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            b.swipeRefresh.isRefreshing = false
        }
    }

    private fun buildLineRealtime(detail: LineDetail?): String {
        detail ?: return "数据获取失败"
        val online = detail.buses.size
        if (online == 0) return "当前无在线车辆"
        val lat = Repo.lastLat
        val lng = Repo.lastLng
        if (lat != 0.0 && lng != 0.0) {
            val nearest = detail.buses
                .filter { it.lat != 0.0 && it.lng != 0.0 }
                .minOfOrNull { Fmt.distanceMeters(lat, lng, it.lat, it.lng).toInt() }
            if (nearest != null) return "在线 $online 辆 · 最近 ${nearest}米"
        }
        return "在线 $online 辆"
    }

    private data class Row(
        val type: String,
        val title: String,
        val sub: String,
        val realtime: String,
        val lineId: String?,
        val physicalStId: String?,
        val cityId: String,
        val sId: String = "",
    )

    private inner class FavAdapter : RecyclerView.Adapter<FavVH>() {
        private val items = ArrayList<Row>()

        fun submit(list: List<Row>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FavVH =
            FavVH(LayoutInflater.from(parent.context).inflate(R.layout.item_fav, parent, false))

        override fun onBindViewHolder(holder: FavVH, position: Int) = holder.bind(items[position])
    }

    private inner class FavVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvType: TextView = view.findViewById(R.id.tvType)
        private val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        private val tvSub: TextView = view.findViewById(R.id.tvSub)
        private val tvEta: TextView = view.findViewById(R.id.tvEta)
        private val btnUnfav: ImageView = view.findViewById(R.id.btnUnfav)

        fun bind(row: Row) {
            tvType.text = row.type
            tvTitle.text = row.title
            tvSub.text = row.sub
            tvEta.text = row.realtime
            btnUnfav.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(itemView.context, R.color.accent),
            )
            btnUnfav.setOnClickListener {
                if (row.lineId != null) Repo.removeFavLine(row.lineId) else
                    Repo.removeFavStop(row.physicalStId.orEmpty())
                load()
            }
            itemView.setOnClickListener {
                val ctx = requireContext()
                if (row.lineId != null) {
                    Nav.line(ctx, row.lineId, row.title, row.cityId)
                } else {
                    Nav.stop(ctx, row.physicalStId.orEmpty(), "", row.sId, row.title, cityId = row.cityId)
                }
            }
        }
    }
}
