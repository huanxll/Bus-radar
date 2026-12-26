package cn.busradar.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 全局数据仓库：城市、缓存、收藏、位置记忆 */
object Repo {

    private const val PREF = "bus_radar"
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (!::sp.isInitialized) {
            sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        }
    }

    // ---------------- 城市 ----------------

    var cityId: String
        get() = sp.getString("city_id", "031") ?: "031"
        set(value) {
            sp.edit().putString("city_id", value).apply()
        }

    var cityName: String
        get() = sp.getString("city_name", "商丘") ?: "商丘"
        set(value) {
            sp.edit().putString("city_name", value).apply()
        }

    fun cityCenter(): LatLng =
        CITY_CENTER[cityName] ?: LatLng(34.4143, 115.6564)

    /** 手动切换城市后不再用 GPS 定位，直接用城市中心附近站点 */
    var useCityCenter: Boolean
        get() = sp.getBoolean("use_city_center", false)
        set(value) {
            sp.edit().putBoolean("use_city_center", value).apply()
        }

    var cityManual: Boolean
        get() = sp.getBoolean("city_manual", false)
        set(value) {
            sp.edit().putBoolean("city_manual", value).apply()
        }

    var cityDetected: Boolean
        get() = sp.getBoolean("city_detected", false)
        set(value) {
            sp.edit().putBoolean("city_detected", value).apply()
        }

    /** 用坐标反查城市并切换（用户未手动选过城市时才自动切） */
    suspend fun detectCity(lat: Double, lng: Double): City? {
        val resp = runCatching { ChelaileApi.reverseCity(lat, lng) }.getOrNull() ?: return null
        val addr = resp.optJSONObject("regeocode")?.optJSONObject("addressComponent") ?: return null
        val cityField = addr.optJSONArray("city")
        val raw = when {
            cityField != null -> addr.optString("province")
            else -> addr.optString("city").ifEmpty { addr.optString("province") }
        }
        if (raw.isEmpty()) return null
        val target = normalizeCity(raw)
        val list = runCatching { cities() }.getOrElse { return null }
        val hit = list.firstOrNull { normalizeCity(it.name) == target }
            ?: list.firstOrNull { normalizeCity(it.name).startsWith(target) || target.startsWith(normalizeCity(it.name)) }
            ?: return null
        if (!cityManual && hit.id != cityId) {
            cityId = hit.id
            cityName = hit.name
            useCityCenter = false
        }
        cityDetected = true
        return hit
    }

    private fun normalizeCity(name: String): String = name
        .replace("特别行政区", "")
        .replace("自治州", "")
        .replace("地区", "")
        .replace("盟", "")
        .replace("市", "")
        .replace("州", "")
        .trim()

    // ---------------- 设置 ----------------

    var refreshSeconds: Int
        get() = sp.getInt("refresh_seconds", 15)
        set(value) {
            sp.edit().putInt("refresh_seconds", value).apply()
        }

    var lastLat: Double
        get() = sp.getString("last_lat", "")?.toDoubleOrNull() ?: 0.0
        set(value) {
            sp.edit().putString("last_lat", value.toString()).apply()
        }

    var lastLng: Double
        get() = sp.getString("last_lng", "")?.toDoubleOrNull() ?: 0.0
        set(value) {
            sp.edit().putString("last_lng", value.toString()).apply()
        }

    fun saveLocation(lat: Double, lng: Double) {
        lastLat = lat
        lastLng = lng
    }

    // ---------------- 接口封装 ----------------

    private var cityCache: List<City>? = null

    suspend fun cities(): List<City> {
        cityCache?.let { return it }
        val json = ChelaileApi.cities()
        val list = Parsers.cities(json)
        if (list.isNotEmpty()) cityCache = list
        return list
    }

    suspend fun nearby(lat: Double, lng: Double, cid: String = cityId): List<NearStop> =
        Parsers.nearStops(ChelaileApi.nearby(cid, lat, lng))

    suspend fun stopDetail(
        cid: String,
        physicalStId: String,
        namesakeStId: String,
        lat: Double? = null,
        lng: Double? = null,
    ): List<StopStation> =
        Parsers.stopStations(
            ChelaileApi.stopDetail(cid, physicalStId, namesakeStId, lat = lat, lng = lng),
        )

    suspend fun lineDetail(
        lineId: String,
        lat: Double? = null,
        lng: Double? = null,
        cid: String = cityId,
    ): LineDetail =
        Parsers.lineDetail(ChelaileApi.lineDetail(cid, lineId, lat, lng))

    suspend fun search(keyword: String, cid: String = cityId): SearchResult =
        Parsers.search(ChelaileApi.search(cid, keyword))

    // ---------------- 收藏 ----------------

    fun favLines(): MutableList<FavLine> {
        val raw = sp.getString("fav_lines", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val out = ArrayList<FavLine>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                FavLine(
                    lineId = o.optString("lineId"),
                    name = o.optString("name"),
                    cityId = o.optString("cityId"),
                    dirText = o.optString("dirText"),
                ),
            )
        }
        return out
    }

    fun favStops(): MutableList<FavStop> {
        val raw = sp.getString("fav_stops", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val out = ArrayList<FavStop>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                FavStop(
                    physicalStId = o.optString("physicalStId"),
                    namesakeStId = o.optString("namesakeStId"),
                    sId = o.optString("sId"),
                    name = o.optString("name"),
                    cityId = o.optString("cityId"),
                ),
            )
        }
        return out
    }

    private fun saveFavLines(list: List<FavLine>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("lineId", it.lineId)
                    .put("name", it.name)
                    .put("cityId", it.cityId)
                    .put("dirText", it.dirText),
            )
        }
        sp.edit().putString("fav_lines", arr.toString()).apply()
    }

    private fun saveFavStops(list: List<FavStop>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("physicalStId", it.physicalStId)
                    .put("namesakeStId", it.namesakeStId)
                    .put("sId", it.sId)
                    .put("name", it.name)
                    .put("cityId", it.cityId),
            )
        }
        sp.edit().putString("fav_stops", arr.toString()).apply()
    }

    fun isFavLine(lineId: String) = favLines().any { it.lineId == lineId }

    fun isFavStop(physicalStId: String) = favStops().any { it.physicalStId == physicalStId }

    /** 返回 true 表示收藏成功，false 表示已取消 */
    fun toggleFavLine(item: FavLine): Boolean {
        val list = favLines()
        val exist = list.firstOrNull { it.lineId == item.lineId }
        return if (exist != null) {
            list.remove(exist)
            saveFavLines(list)
            false
        } else {
            list.add(0, item)
            saveFavLines(list)
            true
        }
    }

    fun toggleFavStop(item: FavStop): Boolean {
        val list = favStops()
        val exist = list.firstOrNull { it.physicalStId == item.physicalStId }
        return if (exist != null) {
            list.remove(exist)
            saveFavStops(list)
            false
        } else {
            list.add(0, item)
            saveFavStops(list)
            true
        }
    }

    fun removeFavLine(lineId: String) {
        val list = favLines()
        list.removeAll { it.lineId == lineId }
        saveFavLines(list)
    }

    fun removeFavStop(physicalStId: String) {
        val list = favStops()
        list.removeAll { it.physicalStId == physicalStId }
        saveFavStops(list)
    }

    // ---------------- 常用城市坐标（无定位时兜底） ----------------

    private val CITY_CENTER = mapOf(
        "北京" to LatLng(39.9087, 116.3975),
        "上海" to LatLng(31.2304, 121.4737),
        "广州" to LatLng(23.1291, 113.2644),
        "深圳" to LatLng(22.5431, 114.0579),
        "杭州" to LatLng(30.2741, 120.1551),
        "成都" to LatLng(30.5728, 104.0668),
        "武汉" to LatLng(30.5928, 114.3055),
        "西安" to LatLng(34.3416, 108.9398),
        "南京" to LatLng(32.0603, 118.7969),
        "重庆" to LatLng(29.5630, 106.5516),
        "天津" to LatLng(39.0842, 117.2009),
        "苏州" to LatLng(31.2989, 120.5853),
        "长沙" to LatLng(28.2282, 112.9388),
        "郑州" to LatLng(34.7466, 113.6254),
        "商丘" to LatLng(34.4143, 115.6564),
        "开封" to LatLng(34.7971, 114.3076),
        "周口" to LatLng(33.6258, 114.6969),
        "济南" to LatLng(36.6512, 117.1201),
        "青岛" to LatLng(36.0671, 120.3826),
        "沈阳" to LatLng(41.8057, 123.4315),
        "合肥" to LatLng(31.8206, 117.2272),
        "福州" to LatLng(26.0745, 119.2965),
        "厦门" to LatLng(24.4798, 118.0894),
        "昆明" to LatLng(25.0389, 102.7183),
        "南宁" to LatLng(22.8170, 108.3665),
        "哈尔滨" to LatLng(45.8038, 126.5350),
        "长春" to LatLng(43.8171, 125.3235),
        "石家庄" to LatLng(38.0428, 114.5149),
        "太原" to LatLng(37.8706, 112.5489),
        "南昌" to LatLng(28.6820, 115.8579),
        "贵阳" to LatLng(26.6470, 106.6302),
        "兰州" to LatLng(36.0611, 103.8343),
        "海口" to LatLng(20.0444, 110.1999),
        "乌鲁木齐" to LatLng(43.8256, 87.6168),
        "呼和浩特" to LatLng(40.8424, 111.7500),
        "银川" to LatLng(38.4872, 106.2309),
        "西宁" to LatLng(36.6171, 101.7782),
        "大连" to LatLng(38.9140, 121.6147),
        "宁波" to LatLng(29.8683, 121.5440),
        "无锡" to LatLng(31.4912, 120.3119),
        "佛山" to LatLng(23.0215, 113.1214),
        "东莞" to LatLng(23.0207, 113.7518),
    )
}
