package cn.busradar.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.Bus
import cn.busradar.app.data.FavLine
import cn.busradar.app.data.LineDetail
import cn.busradar.app.data.Repo
import cn.busradar.app.data.Station
import cn.busradar.app.databinding.ActivityLineDetailBinding
import cn.busradar.app.databinding.ItemBusDetailBinding
import cn.busradar.app.service.ArrivalWatchService
import cn.busradar.app.util.Fmt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LineDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_LINE_ID = "line_id"
        const val EXTRA_LINE_NAME = "line_name"
        const val EXTRA_CITY_ID = "city_id"
    }

    private lateinit var binding: ActivityLineDetailBinding
    private val adapter = StationAdapter()
    private var lineId = ""
    private var lineName = ""
    private var cityId = ""
    private var detail: LineDetail? = null
    private var loading = false

    /** 展开的站点 sId */
    private var expandedSId: String? = null
    private var boardJob: Job? = null

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            load(silent = true)
            handler.postDelayed(this, Repo.refreshSeconds * 1000L)
        }
    }

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val clockFormat = SimpleDateFormat("HH:mm:ss", Locale.CHINA)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLineDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        lineId = intent.getStringExtra(EXTRA_LINE_ID).orEmpty()
        lineName = intent.getStringExtra(EXTRA_LINE_NAME).orEmpty()
        cityId = intent.getStringExtra(EXTRA_CITY_ID).orEmpty().ifEmpty { Repo.cityId }

        findViewById<TextView>(R.id.tvTitle).text = lineName.ifEmpty { "线路详情" }
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.ivAction).apply {
            visibility = View.VISIBLE
            setOnClickListener { load() }
        }

        binding.rvStations.layoutManager = LinearLayoutManager(this)
        binding.rvStations.adapter = adapter
        binding.swipeRefresh.setColorSchemeResources(R.color.primary)
        binding.swipeRefresh.setOnRefreshListener { load() }
        binding.btnSwap.setOnClickListener { swapDirection() }
        binding.btnFav.setOnClickListener { toggleFav() }

        binding.tvEmpty.visibility = View.VISIBLE
        load()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, Repo.refreshSeconds * 1000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        boardJob?.cancel()
        super.onDestroy()
    }

    private fun load(silent: Boolean = false) {
        if (loading) return
        loading = true
        if (!silent) binding.tvEmpty.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val d = Repo.lineDetail(
                    lineId,
                    Repo.lastLat.takeIf { it != 0.0 },
                    Repo.lastLng.takeIf { it != 0.0 },
                    cityId,
                )
                detail = d
                renderHeader(d)
                adapter.submit(d)
                binding.tvEmpty.visibility =
                    if (d.stations.isEmpty() && d.buses.isEmpty()) View.VISIBLE else View.GONE
                binding.tvEmpty.text = "该线路暂无数据（可能已停运或为地铁线路）"
            } catch (e: Exception) {
                binding.tvEmpty.visibility = if (detail == null) View.VISIBLE else View.GONE
                binding.tvEmpty.text = "加载失败：${e.message}"
            } finally {
                loading = false
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun renderHeader(d: LineDetail) {
        val info = d.info
        binding.tvLineTitle.text = info.name.ifEmpty { lineName }
        binding.tvDirectionTag.text = if (info.direction == 0) "去程" else "返程"
        binding.tvLineDir.text = listOf(info.startSn, info.endSn)
            .filter { it.isNotEmpty() }
            .joinToString(" → ")
        val meta = ArrayList<String>(4)
        if (info.firstTime.isNotEmpty() || info.lastTime.isNotEmpty()) {
            meta.add("${info.firstTime}–${info.lastTime}")
        }
        if (info.price.isNotEmpty()) meta.add("票价 ${info.price}")
        if (d.stations.isNotEmpty()) meta.add("共 ${d.stations.size} 站")
        binding.tvMeta.text = meta.joinToString(" · ")

        val nearest = nearestBusMeters(d)
        binding.tvNearest.text = when {
            nearest != null -> "离你最近的车 ${nearest}米"
            d.buses.isNotEmpty() -> "本线路 ${d.buses.size} 辆车在线"
            else -> "当前无在线车辆"
        }
        val desc = ArrayList<String>(2)
        d.depDesc.takeIf { it.isNotEmpty() }?.let { desc.add(it) }
        if (d.buses.isNotEmpty()) desc.add("在线 ${d.buses.size} 辆")
        binding.tvDepDesc.text = desc.joinToString(" · ")

        val fav = Repo.isFavLine(lineId)
        binding.btnFav.setImageResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_outline)
        binding.btnFav.imageTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(this, if (fav) R.color.accent else R.color.text_tertiary),
        )

        val hasReverse = !d.reverse?.lineId.isNullOrEmpty()
        binding.btnSwap.alpha = if (hasReverse) 1f else 0.4f
    }

    private fun nearestBusMeters(d: LineDetail): Int? {
        val lat = Repo.lastLat
        val lng = Repo.lastLng
        if (lat == 0.0 || lng == 0.0) return null
        return d.buses
            .filter { it.lat != 0.0 && it.lng != 0.0 }
            .minOfOrNull { Fmt.distanceMeters(lat, lng, it.lat, it.lng).toInt() }
    }

    private fun swapDirection() {
        val rev = detail?.reverse
        if (rev == null || rev.lineId.isEmpty()) {
            Toast.makeText(this, "该线路暂无反向数据", Toast.LENGTH_SHORT).show()
            return
        }
        boardJob?.cancel()
        expandedSId = null
        adapter.resetBoard()
        lineId = rev.lineId
        detail = null
        load()
    }

    private fun toggleFav() {
        val d = detail ?: return
        val added = Repo.toggleFavLine(
            FavLine(
                lineId = lineId,
                name = d.info.name.ifEmpty { lineName },
                cityId = cityId,
                dirText = listOf(d.info.startSn, d.info.endSn).filter { it.isNotEmpty() }.joinToString(" → "),
            ),
        )
        Toast.makeText(this, if (added) "已收藏该线路" else "已取消收藏", Toast.LENGTH_SHORT).show()
        renderHeader(d)
    }

    // ---------------- 站点展开：最近一辆 + 后一辆 ----------------

    private fun toggleStation(station: Station) {
        if (expandedSId == station.sId) {
            boardJob?.cancel()
            boardJob = null
            expandedSId = null
            adapter.resetBoard()
            return
        }
        boardJob?.cancel()
        expandedSId = station.sId
        adapter.startBoard(station.sId)
        boardJob = lifecycleScope.launch {
            while (isActive && expandedSId == station.sId) {
                fetchBoard(station)
                delay(Repo.refreshSeconds * 1000L)
            }
        }
    }

    private suspend fun fetchBoard(station: Station) {
        var list: List<Bus> = emptyList()
        var note = ""
        if (station.physicalStId.isEmpty()) {
            note = "该站点缺少标识，无法查询实时到站"
        } else {
            try {
                val stops = Repo.stopDetail(
                    cityId,
                    station.physicalStId,
                    station.namesakeStId,
                    Repo.lastLat.takeIf { it != 0.0 },
                    Repo.lastLng.takeIf { it != 0.0 },
                )
                val lines = stops.flatMap { it.lines }
                val match = lines.firstOrNull { it.lineId == lineId }
                    ?: lines.firstOrNull { it.name == (detail?.info?.name ?: lineName) }
                if (match == null) {
                    note = "该站未返回本线路数据（可能为单向站点）"
                } else {
                    list = match.sortedBuses()
                    note = if (list.isEmpty()) {
                        "本线路暂无在线车辆"
                    } else {
                        "${match.name} 实时 · ${clockFormat.format(Date())} 更新 · ≈ 为按距离估算"
                    }
                }
            } catch (e: Exception) {
                note = "获取失败：${e.message ?: "网络错误"}"
            }
        }
        if (expandedSId != station.sId) return
        adapter.updateBoard(list, note)
    }

    private fun askReminder(station: Station) {
        val d = detail ?: return
        val options = arrayOf("提前 1 站提醒", "提前 2 站提醒", "提前 3 站提醒")
        AlertDialog.Builder(this)
            .setTitle("到站提醒：${station.sn}")
            .setItems(options) { _, which ->
                ensureNotificationPermission()
                ArrivalWatchService.start(
                    this,
                    lineId,
                    d.info.name.ifEmpty { lineName },
                    station.order,
                    station.sn,
                    which + 1,
                    cityId,
                )
                Toast.makeText(this, "已开启提醒，公交快到站时会通知你", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private inner class StationAdapter : RecyclerView.Adapter<StationVH>() {
        private var stations: List<Station> = emptyList()
        private var buses: List<Bus> = emptyList()

        private var expandedSId: String? = null
        private var boardBuses: List<Bus> = emptyList()
        private var boardNote: String = ""

        fun submit(d: LineDetail) {
            stations = d.stations
            buses = d.buses
            notifyDataSetChanged()
        }

        fun startBoard(sId: String) {
            expandedSId = sId
            boardBuses = emptyList()
            boardNote = "正在获取该站实时到站…"
            notifyItemChanged(indexOf(sId))
        }

        fun updateBoard(list: List<Bus>, note: String) {
            val sId = expandedSId ?: return
            boardBuses = list
            boardNote = note
            notifyItemChanged(indexOf(sId))
        }

        /** 同车在线路详情里的到某站的剩余秒数（可能为空） */
        fun travelOf(busId: String, order: Int): Int? {
            if (busId.isEmpty()) return null
            return buses.firstOrNull { it.busId == busId }?.travels?.get(order)?.takeIf { it > 0 }
        }

        fun resetBoard() {
            val old = expandedSId
            expandedSId = null
            boardBuses = emptyList()
            boardNote = ""
            if (old != null) notifyItemChanged(indexOf(old))
        }

        private fun indexOf(sId: String): Int {
            val i = stations.indexOfFirst { it.sId == sId }
            return if (i < 0) 0 else i
        }

        override fun getItemCount(): Int = stations.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StationVH =
            StationVH(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_station, parent, false),
            )

        override fun onBindViewHolder(holder: StationVH, position: Int) {
            val station = stations[position]
            val busHere = buses.any { it.order == station.order }
            val eta = buses.mapNotNull { it.travels[station.order] }.filter { it > 0 }.minOrNull()
            val expanded = station.sId == expandedSId
            holder.bind(
                station = station,
                isFirst = position == 0,
                isLast = position == stations.lastIndex,
                busHere = busHere,
                etaSeconds = eta,
                expanded = expanded,
                boardBuses = if (expanded) boardBuses else emptyList(),
                boardNote = if (expanded) boardNote else "",
            )
        }
    }

    private inner class StationVH(view: View) : RecyclerView.ViewHolder(view) {
        private val rowHeader: View = view.findViewById(R.id.rowHeader)
        private val btnBell: View = view.findViewById(R.id.btnBell)
        private val panelDetail: View = view.findViewById(R.id.panelDetail)
        private val tvBoardNote: TextView = view.findViewById(R.id.tvBoardNote)
        private val llBoardRows: LinearLayout = view.findViewById(R.id.llBoardRows)
        private val tvOrder: TextView = view.findViewById(R.id.tvOrder)
        private val tvStationName: TextView = view.findViewById(R.id.tvStationName)
        private val tvMetro: TextView = view.findViewById(R.id.tvMetro)
        private val tvBusTag: TextView = view.findViewById(R.id.tvBusTag)
        private val vLineTop: View = view.findViewById(R.id.vLineTop)
        private val vLineBottom: View = view.findViewById(R.id.vLineBottom)

        fun bind(
            station: Station,
            isFirst: Boolean,
            isLast: Boolean,
            busHere: Boolean,
            etaSeconds: Int?,
            expanded: Boolean,
            boardBuses: List<Bus>,
            boardNote: String,
        ) {
            val ctx = itemView.context
            tvOrder.text = station.order.toString()
            setStationTitle(station.sn, etaSeconds, busHere)
            tvOrder.setBackgroundResource(
                if (busHere) R.drawable.bg_station_circle_active else R.drawable.bg_station_circle,
            )
            tvOrder.setTextColor(
                ContextCompat.getColor(ctx, if (busHere) R.color.white else R.color.text_secondary),
            )
            tvStationName.setTextColor(
                ContextCompat.getColor(ctx, if (busHere) R.color.primary_dark else R.color.text_primary),
            )
            vLineTop.visibility = if (isFirst) View.INVISIBLE else View.VISIBLE
            vLineBottom.visibility = if (isLast) View.INVISIBLE else View.VISIBLE
            vLineTop.setBackgroundColor(ContextCompat.getColor(ctx, R.color.divider))
            vLineBottom.setBackgroundColor(ContextCompat.getColor(ctx, R.color.divider))

            if (station.metros.isNotEmpty()) {
                tvMetro.visibility = View.VISIBLE
                tvMetro.text = "可换乘 " + station.metros.joinToString("、")
            } else {
                tvMetro.visibility = View.GONE
            }

            tvBusTag.visibility = if (busHere) View.VISIBLE else View.GONE

            // 点站点名：就地展开该站最近两辆车；右侧铃铛：到站提醒
            rowHeader.setOnClickListener { toggleStation(station) }
            btnBell.setOnClickListener { askReminder(station) }

            panelDetail.visibility = if (expanded) View.VISIBLE else View.GONE
            llBoardRows.removeAllViews()
            if (!expanded) return

            tvBoardNote.text = boardNote
            tvBoardNote.visibility = if (boardNote.isEmpty()) View.GONE else View.VISIBLE

            val gap = (4 * ctx.resources.displayMetrics.density).toInt()
            boardBuses.take(2).forEachIndexed { i, bus ->
                val row = ItemBusDetailBinding.inflate(LayoutInflater.from(ctx), llBoardRows, false)
                val isFirstBus = i == 0
                row.tvBadge.text = if (isFirstBus) "最近" else "后一辆"
                row.tvBadge.setBackgroundResource(
                    if (isFirstBus) R.drawable.bg_chip_primary else R.drawable.bg_chip_gray_soft,
                )
                row.tvBadge.setTextColor(
                    ContextCompat.getColor(ctx, if (isFirstBus) R.color.primary_dark else R.color.text_secondary),
                )
                row.tvBusName.text = bus.busId.ifEmpty { "车牌号未知" }
                row.tvBusMeta.text = busMeta(bus, station.order)
                val (etaText, estimated) = etaFor(bus, station.order)
                row.tvBusEta.text = etaText
                row.tvBusEta.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        when {
                            estimated -> R.color.text_secondary
                            etaText == "时间未知" -> R.color.text_tertiary
                            else -> R.color.primary
                        },
                    ),
                )
                if (i > 0) {
                    (row.root.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = gap
                }
                llBoardRows.addView(row.root)
            }

            if (boardBuses.isEmpty()) {
                llBoardRows.visibility = View.GONE
            } else {
                llBoardRows.visibility = View.VISIBLE
            }
        }

        /** 站名后面直接跟本线路下一辆车到该站的时间 */
        private fun setStationTitle(name: String, etaSeconds: Int?, busHere: Boolean) {
            val ctx = itemView.context
            if (busHere || etaSeconds == null) {
                tvStationName.text = name
                return
            }
            val etaText = if (etaSeconds < 60) "即将到站" else "${(etaSeconds + 30) / 60}分"
            val builder = android.text.SpannableStringBuilder(name).append("   ").append(etaText)
            val start = builder.length - etaText.length
            builder.setSpan(
                android.text.style.ForegroundColorSpan(ContextCompat.getColor(ctx, R.color.primary)),
                start, builder.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            builder.setSpan(
                android.text.style.RelativeSizeSpan(0.8f),
                start, builder.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            builder.setSpan(
                android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                start, builder.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            tvStationName.text = builder
        }

        private fun busMeta(bus: Bus, targetOrder: Int): String {
            val parts = ArrayList<String>(2)
            val atThisStation = bus.order == targetOrder && bus.order > 0
            if (atThisStation) {
                parts.add("车辆已在此站")
            } else if (bus.distanceToDest > 0) {
                parts.add("距本站 " + meters(bus.distanceToDest))
            }
            val left = Fmt.stationsLeft(bus, targetOrder)
            when {
                atThisStation -> Unit
                left > 0 -> parts.add("还有 $left 站")
                left == 0 -> parts.add("即将到站")
            }
            return parts.joinToString(" · ")
        }

        private fun meters(m: Int): String =
            if (m < 1000) "$m 米" else String.format(Locale.CHINA, "%.1f 公里", m / 1000.0)

        /**
         * 上游对部分车不给时间（travelTime = -1），此时先用同车在线路详情里的
         * 分段预估（travels）补，再不行按距离估算，避免直接显示“时间未知”。
         */
        private fun etaFor(bus: Bus, targetOrder: Int): Pair<String, Boolean> {
            if (bus.order == targetOrder && bus.order > 0) return "已到站" to false
            val fallback = adapter.travelOf(bus.busId, targetOrder) ?: -1
            return Fmt.etaDisplay(bus.travelTime, bus.distanceToDest, fallback)
        }
    }
}
