package cn.busradar.app.util

import cn.busradar.app.data.Bus
import kotlin.math.roundToInt

object Fmt {

    /** 剩余秒数 → “即将到站 / 3分钟 / 1小时5分” */
    fun eta(seconds: Int): String {
        if (seconds < 0) return "—"
        if (seconds < 60) return "即将到站"
        if (seconds < 3600) return "${(seconds + 30) / 60}分钟"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (m == 0) "${h}小时" else "${h}小时${m}分"
    }

    /** 城市公交平均行驶速度（米/秒），约 19 公里/时，含进出站与红灯 */
    private const val BUS_SPEED_MPS = 5.3

    /** 按距离估算剩余分钟（至少 1 分钟） */
    fun estimatedMinutes(meters: Int): Int =
        ((meters / BUS_SPEED_MPS) / 60.0).roundToInt().coerceAtLeast(1)

    /**
     * 到站文案：优先上游时间，其次同车在其它接口的预估，最后按距离估算。
     * @return first=显示文案，second=是否为估算值
     */
    fun etaDisplay(travelTime: Int, distanceToDest: Int, fallbackSeconds: Int = -1): Pair<String, Boolean> {
        val seconds = when {
            travelTime > 0 -> travelTime
            fallbackSeconds > 0 -> fallbackSeconds
            else -> -1
        }
        return when {
            seconds >= 60 -> eta(seconds) to false
            seconds in 1..59 -> "即将到站" to false
            distanceToDest > 0 -> "≈" + estimatedMinutes(distanceToDest) + "分钟" to true
            else -> "时间未知" to false
        }
    }

    /** 还有几站（目标站序 - 车辆站序）；站序不可信（0/未发车）时返回 -1 */
    fun stationsLeft(bus: Bus, targetOrder: Int): Int {
        if (targetOrder <= 0 || bus.order <= 0) return -1
        return (targetOrder - bus.order).coerceAtLeast(0)
    }

    fun etaSub(bus: Bus, targetOrder: Int): String {
        val left = stationsLeft(bus, targetOrder)
        return when {
            left == 0 -> "已到本站"
            left > 0 -> "还有 $left 站"
            bus.distanceToDest > 0 -> "${bus.distanceToDest} 米"
            else -> ""
        }
    }

    fun distance(meters: Int): String = when {
        meters < 0 -> ""
        meters < 1000 -> "${meters}m"
        else -> String.format("%.1fkm", meters / 1000.0)
    }

    fun capacity(capacity: Int): String = when (capacity) {
        0 -> "较空"
        1 -> "适中"
        2 -> "拥挤"
        else -> ""
    }

    /** 两点间距离（米），Haversine */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return 2 * r * Math.asin(Math.sqrt(a))
    }

    fun clock(millis: Long): String {
        if (millis <= 0) return ""
        val f = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA)
        return f.format(java.util.Date(millis))
    }
}
