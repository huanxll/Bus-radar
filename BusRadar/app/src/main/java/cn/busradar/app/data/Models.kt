package cn.busradar.app.data

import org.json.JSONArray
import org.json.JSONObject

/** 经纬度（WGS84，与车来了接口一致） */
data class LatLng(val lat: Double, val lng: Double)

/** 一辆车 */
data class Bus(
    val busId: String,
    val order: Int,
    val travelTime: Int,      // 预计到站剩余秒数，-1 表示未知
    val arrivalTime: Long,
    val distanceToDest: Int,  // 距目标站米数
    val capacity: Int,        // 0 宽松 1 适中 2 拥挤
    val lat: Double,
    val lng: Double,
    val nextStation: String,
    /** 站序 → 预计到达剩余秒数（来自 travels 数组） */
    val travels: Map<Int, Int> = emptyMap(),
)

/** 某站点上的一条线路 + 实时车辆 */
data class LineAtStop(
    val lineId: String,
    val name: String,
    val direction: Int,
    val startSn: String,
    val endSn: String,
    val firstTime: String,
    val lastTime: String,
    val price: String,
    val status: String,        // 等待发车 / 不在运营时间 / 空=运行中
    val preArrivalTime: String,
    val targetOrder: Int,
    val buses: List<Bus>,
) {
    fun sortedBuses(): List<Bus> = buses
        .filter { it.travelTime > 0 || it.distanceToDest > 0 || it.order > 0 }
        .sortedWith(
            compareBy<Bus> { if (it.travelTime > 0) 0 else 1 }
                .thenBy { if (it.travelTime > 0) it.travelTime else Int.MAX_VALUE }
                .thenBy { if (it.distanceToDest > 0) it.distanceToDest else Int.MAX_VALUE },
        )

    fun bestBus(): Bus? = sortedBuses().firstOrNull()
}

data class NearStop(
    val sId: String,
    val sn: String,
    val distance: Int,
    val isSubway: Boolean,
    val physicalStId: String,
    val namesakeStId: String,
    val lines: List<LineAtStop>,
)

data class StopStation(
    val sId: String,
    val sn: String,
    val distance: Int,
    val lines: List<LineAtStop>,
    val metros: List<String>,
)

data class Station(
    val order: Int,
    val sId: String,
    val sn: String,
    val lat: Double,
    val lng: Double,
    val physicalStId: String,
    val namesakeStId: String,
    val metros: List<String>,
)

data class LineInfo(
    val lineId: String,
    val name: String,
    val direction: Int,
    val startSn: String,
    val endSn: String,
    val firstTime: String,
    val lastTime: String,
    val price: String,
    val stationsNum: Int,
)

data class LineDetail(
    val info: LineInfo,
    val stations: List<Station>,
    val buses: List<Bus>,
    val reverse: LineInfo?,
    val depDesc: String,
    val targetOrder: Int,
)

data class SearchLine(
    val lineId: String,
    val name: String,
    val startSn: String,
    val endSn: String,
    val direction: Int,
)

data class SearchStation(
    val sId: String,
    val sn: String,
    val physicalStId: String,
    val namesakeStId: String,
    val address: String,
)

data class SearchResult(
    val lines: List<SearchLine>,
    val stations: List<SearchStation>,
)

data class City(
    val id: String,
    val name: String,
    val pinyin: String,
    val hot: Boolean,
    val subway: Boolean,
)

data class FavLine(
    val lineId: String,
    val name: String,
    val cityId: String,
    val dirText: String,
)

data class FavStop(
    val physicalStId: String,
    val namesakeStId: String,
    val sId: String,
    val name: String,
    val cityId: String,
)

/** 上游 JSON → 模型 */
object Parsers {

    private fun JSONArray?.objList(): List<JSONObject> {
        if (this == null) return emptyList()
        val out = ArrayList<JSONObject>(length())
        for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
        return out
    }

    fun bus(o: JSONObject): Bus = Bus(
        busId = o.optString("busId"),
        order = o.optInt("order", -1),
        travelTime = o.optInt("travelTime", -1),
        arrivalTime = o.optLong("arrivalTime", -1L),
        distanceToDest = o.optInt("distanceToDest", -1),
        capacity = o.optInt("capacity", 0),
        lat = o.optDouble("lat", 0.0),
        lng = o.optDouble("lng", 0.0),
        nextStation = o.optString("nextStationName"),
        travels = buildMap {
            val arr = o.optJSONArray("travels") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val order = t.optInt("order", -1)
                val time = t.optInt("travelTime", -1)
                if (order > 0 && time > 0) put(order, time)
            }
        },
    )

    fun lineAtStop(o: JSONObject): LineAtStop {
        val line = o.optJSONObject("line") ?: JSONObject()
        val target = o.optJSONObject("targetStation")
        val status = line.optString("shortDesc").ifEmpty { line.optString("nextOperationTimeDesc") }
        return LineAtStop(
            lineId = line.optString("lineId"),
            name = line.optString("name"),
            direction = line.optInt("direction", 0),
            startSn = line.optString("startSn"),
            endSn = line.optString("endSn"),
            firstTime = line.optString("firstTime"),
            lastTime = line.optString("lastTime"),
            price = line.optString("price"),
            status = status,
            preArrivalTime = o.optString("preArrivalTime"),
            targetOrder = target?.optInt("order", -1) ?: -1,
            buses = o.optJSONArray("stnStates").objList().map { bus(it) },
        )
    }

    fun nearStops(json: JSONObject): List<NearStop> =
        json.optJSONArray("nearSts").objList().map { s ->
            NearStop(
                sId = s.optString("sId"),
                sn = s.optString("sn"),
                distance = s.optInt("distance", -1),
                isSubway = s.optInt("isSubway", 0) == 1,
                physicalStId = s.optString("physicalStId"),
                namesakeStId = s.optString("namesakeStId"),
                lines = s.optJSONArray("lines").objList().map { lineAtStop(it) },
            )
        }

    fun stopStations(json: JSONObject): List<StopStation> =
        json.optJSONArray("stationList").objList().map { st ->
            StopStation(
                sId = st.optString("sId"),
                sn = st.optString("sn"),
                distance = st.optInt("distance", -1),
                lines = st.optJSONArray("lines").objList().map { lineAtStop(it) },
                metros = st.optJSONArray("metros").objList().mapNotNull { it.optString("fullName").ifEmpty { null } },
            )
        }

    private fun lineInfo(o: JSONObject): LineInfo = LineInfo(
        lineId = o.optString("lineId"),
        name = o.optString("name"),
        direction = o.optInt("direction", 0),
        startSn = o.optString("startSn"),
        endSn = o.optString("endSn"),
        firstTime = o.optString("firstTime"),
        lastTime = o.optString("lastTime"),
        price = o.optString("price"),
        stationsNum = o.optInt("stationsNum", 0),
    )

    fun lineDetail(json: JSONObject): LineDetail {
        val line = json.optJSONObject("line") ?: JSONObject()
        val stations = json.optJSONArray("stations").objList().map { s ->
            Station(
                order = s.optInt("order", 0),
                sId = s.optString("sId"),
                sn = s.optString("sn"),
                lat = s.optDouble("wgsLat", 0.0),
                lng = s.optDouble("wgsLng", 0.0),
                physicalStId = s.optString("physicalStId"),
                namesakeStId = s.optString("namesakeStId"),
                metros = s.optJSONArray("metros").objList()
                    .mapNotNull { it.optString("fullName").ifEmpty { null } },
            )
        }
        val rev = json.optJSONArray("otherlines").objList().firstOrNull()?.let { lineInfo(it) }
        return LineDetail(
            info = lineInfo(line),
            stations = stations,
            buses = json.optJSONArray("buses").objList().map { bus(it) },
            reverse = rev,
            depDesc = json.optString("depDesc"),
            targetOrder = json.optInt("targetOrder", -1),
        )
    }

    fun search(json: JSONObject): SearchResult {
        val r = json.optJSONObject("result") ?: JSONObject()
        val lines = r.optJSONArray("lines").objList().map {
            SearchLine(
                lineId = it.optString("lineId"),
                name = it.optString("name").ifEmpty { it.optString("lineNo") },
                startSn = it.optString("startSn"),
                endSn = it.optString("endSn"),
                direction = it.optInt("direction", 0),
            )
        }
        val stations = r.optJSONArray("stations").objList().map {
            SearchStation(
                sId = it.optString("sId"),
                sn = it.optString("sn"),
                physicalStId = it.optString("physicalStId"),
                namesakeStId = it.optString("namesakeStId"),
                address = it.optString("address").ifEmpty { it.optString("sn1Address") },
            )
        }
        return SearchResult(lines, stations)
    }

    fun cities(json: JSONObject): List<City> =
        json.optJSONArray("cityList").objList()
            .filter { it.optInt("isSupport", 1) == 1 }
            .map {
                City(
                    id = it.optString("cityId"),
                    name = it.optString("cityName"),
                    pinyin = it.optString("pinyin"),
                    hot = it.optInt("isHot", 0) == 1,
                    subway = it.optInt("supportSubway", 0) == 1,
                )
            }
}
