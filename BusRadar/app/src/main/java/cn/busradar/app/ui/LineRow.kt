package cn.busradar.app.ui

import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import cn.busradar.app.R
import cn.busradar.app.data.LineAtStop
import cn.busradar.app.util.Fmt

/** 一行“线路 + 到站时间”的渲染逻辑，附近站点/站点详情共用 */
object LineRow {

    fun bind(view: View, item: LineAtStop, onClick: (() -> Unit)? = null) {
        val tvName = view.findViewById<TextView>(R.id.tvLineName)
        val tvDest = view.findViewById<TextView>(R.id.tvDest)
        val tvStatus = view.findViewById<TextView>(R.id.tvStatus)
        val tvEta = view.findViewById<TextView>(R.id.tvEta)
        val tvEtaSub = view.findViewById<TextView>(R.id.tvEtaSub)
        val ctx = view.context

        tvName.text = item.name.ifEmpty { "—" }
        tvDest.text = when {
            item.endSn.isNotEmpty() -> "开往 ${item.endSn}"
            item.startSn.isNotEmpty() -> item.startSn
            else -> ""
        }

        val buses = item.sortedBuses()
        val first = buses.firstOrNull()
        if (first != null && first.travelTime >= 0) {
            tvEta.text = Fmt.eta(first.travelTime)
            tvEtaSub.text = Fmt.etaSub(first, item.targetOrder)
            tvEta.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (first.travelTime <= 120) R.color.accent else R.color.primary,
                ),
            )
        } else {
            val fallback = when {
                item.preArrivalTime.isNotEmpty() -> item.preArrivalTime
                item.status.isNotEmpty() -> item.status
                else -> "暂无实时车"
            }
            tvEta.text = fallback
            tvEtaSub.text = if (item.preArrivalTime.isNotEmpty()) "预计发车" else ""
            tvEta.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
        }

        val parts = ArrayList<String>(3)
        if (item.status.isNotEmpty() && first != null) parts.add(item.status)
        val second = buses.getOrNull(1)
        if (second != null && second.travelTime > 0) parts.add("下一班 ${Fmt.eta(second.travelTime)}")
        val cap = Fmt.capacity(first?.capacity ?: -1)
        if (cap.isNotEmpty()) parts.add(cap)
        tvStatus.text = parts.joinToString(" · ")
        tvStatus.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE

        if (onClick != null) view.setOnClickListener { onClick() }
    }
}
