package cn.busradar.app.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.busradar.app.R
import cn.busradar.app.data.Bus
import cn.busradar.app.data.LineAtStop
import cn.busradar.app.data.Repo
import cn.busradar.app.databinding.ActivityStopDetailBinding
import cn.busradar.app.util.Fmt
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 站点实时看板：列出经过该站的所有线路，每条线路展示
 * 「最近一辆」和「后一辆」车的距离、剩余站数、预计到站时间。
 */
class StopDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PHY_ID = "phy_id"
        const val EXTRA_NAMESAKE_ID = "namesake_id"
        const val EXTRA_SID = "sid"
        const val EXTRA_STOP_NAME = "stop_name"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
        const val EXTRA_CITY_ID = "city_id"
    }

    private lateinit var binding: ActivityStopDetailBinding
    private val adapter = LineAdapter()
    private var phyId = ""
    private var namesakeId = ""
    private var stopName = ""
    private var lat = 0.0
    private var lng = 0.0
    private var cityId = ""
    private var loading = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            load()
            handler.postDelayed(this, Repo.refreshSeconds * 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStopDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        phyId = intent.getStringExtra(EXTRA_PHY_ID).orEmpty()
        namesakeId = intent.getStringExtra(EXTRA_NAMESAKE_ID).orEmpty()
        stopName = intent.getStringExtra(EXTRA_STOP_NAME).orEmpty().ifEmpty { "站点详情" }
        lat = intent.getDoubleExtra(EXTRA_LAT, 0.0)
        lng = intent.getDoubleExtra(EXTRA_LNG, 0.0)
        cityId = intent.getStringExtra(EXTRA_CITY_ID).orEmpty().ifEmpty { Repo.cityId }

        findViewById<TextView>(R.id.tvTitle).text = stopName
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.ivAction).apply {
            visibility = View.VISIBLE
            setOnClickListener { load() }
        }

        binding.rvLines.layoutManager = LinearLayoutManager(this)
        binding.rvLines.adapter = adapter
        binding.rvLines.setBackgroundColor(ContextCompat.getColor(this, R.color.white))
        binding.rvLines.addItemDecoration(
            DividerItemDecoration(this, DividerItemDecoration.VERTICAL).apply {
                ContextCompat.getDrawable(this@StopDetailActivity, R.drawable.divider_line)
                    ?.let { setDrawable(it) }
            },
        )
        val pad = (14 * resources.displayMetrics.density).toInt()
        binding.rvLines.setPadding(0, 0, 0, pad)

        binding.swipeRefresh.setColorSchemeResources(R.color.primary)
        binding.swipeRefresh.setOnRefreshListener { load() }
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

    private fun load() {
        if (loading) return
        loading = true
        lifecycleScope.launch {
            try {
                val stations = Repo.stopDetail(
                    cityId,
                    phyId,
                    namesakeId,
                    lat.takeIf { it != 0.0 },
                    lng.takeIf { it != 0.0 },
                )
                val lines = ArrayList<LineAtStop>()
                stations.forEach { st -> lines.addAll(st.lines) }
                val dedup = lines.distinctBy { it.lineId + "_" + it.direction }
                    .sortedWith(compareBy({ it.sortedBuses().isEmpty() }, { it.name }))
                adapter.submit(dedup)
                binding.tvEmpty.visibility = if (dedup.isEmpty()) View.VISIBLE else View.GONE
                binding.tvEmpty.text = "该站点暂无实时到站信息"
                val time = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
                binding.tvSummary.text =
                    "共 ${dedup.size} 条线路 · 每 ${Repo.refreshSeconds} 秒自动刷新 · 更新于 $time · ≈ 为按距离估算"
            } catch (e: Exception) {
                binding.tvEmpty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
                binding.tvEmpty.text = "加载失败：${e.message}"
                binding.tvSummary.text = "数据获取失败，下拉重试"
            } finally {
                loading = false
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private inner class LineAdapter : RecyclerView.Adapter<LineVH>() {
        private val items = ArrayList<LineAtStop>()

        fun submit(list: List<LineAtStop>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineVH =
            LineVH(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_stop_line_block, parent, false),
            )

        override fun onBindViewHolder(holder: LineVH, position: Int) = holder.bind(items[position])
    }

    private inner class LineVH(view: View) : RecyclerView.ViewHolder(view) {
        private val busContainer: LinearLayout = view.findViewById(R.id.busContainer)
        private val density = view.resources.displayMetrics.density

        fun bind(item: LineAtStop) {
            LineRow.bind(itemView, item) {
                Nav.line(this@StopDetailActivity, item.lineId, item.name, cityId)
            }
            busContainer.removeAllViews()
            val buses = item.sortedBuses().take(2)
            if (buses.isEmpty()) {
                val tv = TextView(itemView.context).apply {
                    text = "该线路暂无实时车辆上报"
                    setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                    textSize = 10.5f
                    setPadding(0, dp(4), 0, dp(8))
                }
                busContainer.addView(tv)
                return
            }
            buses.forEachIndexed { index, bus ->
                val row = LayoutInflater.from(itemView.context)
                    .inflate(R.layout.item_bus_detail, busContainer, false)
                bindBusRow(row, bus, index, item.targetOrder)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                if (index == 0) lp.bottomMargin = dp(5)
                busContainer.addView(row, lp)
            }
        }

        private fun bindBusRow(row: View, bus: Bus, index: Int, targetOrder: Int) {
            val tvBadge = row.findViewById<TextView>(R.id.tvBadge)
            val tvName = row.findViewById<TextView>(R.id.tvBusName)
            val tvMeta = row.findViewById<TextView>(R.id.tvBusMeta)
            val tvEta = row.findViewById<TextView>(R.id.tvBusEta)
            val ctx = row.context

            tvBadge.text = when (index) {
                0 -> "最近"
                1 -> "后一辆"
                else -> "第${index + 1}辆"
            }
            tvBadge.setBackgroundResource(
                if (index == 0) R.drawable.bg_chip_primary else R.drawable.bg_chip_gray_soft,
            )
            tvBadge.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (index == 0) R.color.primary_dark else R.color.text_secondary,
                ),
            )

            tvName.text = bus.busId.ifEmpty { "车辆${index + 1}" }

            val meta = ArrayList<String>(3)
            if (bus.distanceToDest > 0) meta.add("距本站 ${Fmt.distance(bus.distanceToDest)}")
            val left = Fmt.stationsLeft(bus, targetOrder)
            if (left > 0) meta.add("还有 $left 站")
            if (left == 0) meta.add("已到本站")
            tvMeta.text = if (meta.isEmpty()) "暂无位置信息" else meta.joinToString(" · ")

            val (etaText, estimated) = Fmt.etaDisplay(bus.travelTime, bus.distanceToDest)
            tvEta.text = etaText
            tvEta.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    when {
                        estimated -> R.color.text_secondary
                        etaText == "时间未知" -> R.color.text_tertiary
                        bus.travelTime in 1..120 -> R.color.accent
                        else -> R.color.primary
                    },
                ),
            )
        }

        private fun dp(v: Int): Int = (v * density).toInt()
    }
}
