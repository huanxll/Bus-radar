package cn.busradar.app.data

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class ApiException(message: String) : Exception(message)

/**
 * 车来了（chelaile）小程序接口客户端。
 *
 * 请求签名：把参数按 `"k"="v"` 用 & 连接后追加固定盐做 MD5；
 * 返回体可能被 AES-256-ECB 加密（encryptResult 字段），需解密后才是业务 JSON。
 */
object ChelaileApi {

    private const val TAG = "ChelaileApi"
    private const val DOMAIN = "https://web.chelaile.net.cn"
    private const val PATH = "/api"
    private const val SALT = "qwihrnbtmj"
    private const val AES_KEY = "FF32AE65FBFD19414EAAFF6291A54B42"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/132.0.0.0 Safari/537.36 MicroMessenger/7.0.20.1781(0x6700143B) " +
            "NetType/WIFI MiniProgramEnv/Windows WindowsWechat/WMPF WindowsWechat(0x63090a13) " +
            "UnifiedPCWindowsWechat(0xf254160a) XWEB/18055"

    private val defaults = linkedMapOf(
        "s" to "h5",
        "wxs" to "wx_app",
        "sign" to "1",
        "h5RealData" to "1",
        "v" to "3.11.28",
        "src" to "weixinapp_cx",
        "ctm_mp" to "mp_wx",
        "vc" to "2",
        "favoriteGray" to "1",
        "gpstype" to "wgs",
        "geo_type" to "wgs",
        "scene" to "1256",
    )

    // ---------------- 业务接口 ----------------

    suspend fun cities(): JSONObject = get("/wwd/ncitylist", emptyMap(), useApiPrefix = false)

    suspend fun nearby(cityId: String, lat: Double, lng: Double): JSONObject = get(
        "/bus/stop!encryptedHomePage.action",
        linkedMapOf(
            "cityId" to cityId,
            "localCityId" to "undefined",
            "lat" to lat.toString(),
            "lng" to lng.toString(),
            "geo_lat" to lat.toString(),
            "geo_lng" to lng.toString(),
            "type" to "5",
            "permission" to "0",
        ),
    )

    suspend fun stopDetail(
        cityId: String,
        physicalStId: String,
        namesakeStId: String,
        firstLineId: String = "",
        lat: Double? = null,
        lng: Double? = null,
    ): JSONObject = get(
        "/bus/stop!encryptedPhyStnDetail.action",
        linkedMapOf(
            "cityId" to cityId,
            "localCityId" to cityId,
            "physicalStId" to physicalStId,
            "namesakeStId" to namesakeStId,
            "firstLineId" to firstLineId,
            "stationId" to "",
            "lat" to (lat?.toString() ?: ""),
            "lng" to (lng?.toString() ?: ""),
            "geo_lat" to (lat?.toString() ?: ""),
            "geo_lng" to (lng?.toString() ?: ""),
            "actionState" to "1",
            "permission" to "0",
        ),
    )

    suspend fun lineDetail(cityId: String, lineId: String, lat: Double?, lng: Double?): JSONObject = get(
        "/bus/line!encryptedLineDetail.action",
        linkedMapOf(
            "cityId" to cityId,
            "localCityId" to cityId,
            "lineId" to lineId,
            "lat" to (lat?.toString() ?: ""),
            "lng" to (lng?.toString() ?: ""),
            "geo_lat" to (lat?.toString() ?: ""),
            "geo_lng" to (lng?.toString() ?: ""),
        ),
    )

    suspend fun search(cityId: String, keyword: String): JSONObject = get(
        "/bus/query!nSearch.action",
        linkedMapOf(
            "cityId" to cityId,
            "localCityId" to cityId,
            "key" to keyword,
            "supportPhyStn" to "true",
        ),
    )

    /** 逆地理：用坐标反查所在城市，用于自动识别城市 */
    suspend fun reverseCity(lat: Double, lng: Double): JSONObject = get(
        "/transfer/transit!getLocationByGps.action",
        linkedMapOf(
            "lat" to lat.toString(),
            "lng" to lng.toString(),
            "geo_lat" to lat.toString(),
            "geo_lng" to lng.toString(),
            "gpsType" to "wgs",
            "gpstype" to "wgs",
            "geo_type" to "wgs",
        ),
    )

    // ---------------- HTTP / 签名 / 解密 ----------------

    private suspend fun get(
        path: String,
        params: Map<String, String>,
        useApiPrefix: Boolean = true,
    ): JSONObject = withContext(Dispatchers.IO) {
        val all = LinkedHashMap(defaults)
        all.putAll(params)
        all["cryptoSign"] = md5(
            all.entries.joinToString("&") { "\"${it.key}\"=\"${it.value}\"" } + SALT,
        )
        val query = all.entries.joinToString("&") {
            "${enc(it.key)}=${enc(it.value)}"
        }
        val base = if (useApiPrefix) DOMAIN + PATH else DOMAIN
        var lastError: Exception? = null
        for (attempt in 1..2) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$base$path?$query").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty(
                        "Referer",
                        "https://servicewechat.com/wx71d589ea01ce3321/814/page-frame.html",
                    )
                    setRequestProperty("Accept", "*/*")
                    setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                if (code !in 200..299) throw ApiException("服务器返回 $code")
                return@withContext parse(body)
            } catch (e: ApiException) {
                lastError = e
                if (attempt == 2) throw e
            } catch (e: Exception) {
                Log.w(TAG, "request $path failed (attempt $attempt): ${e.message}")
                lastError = ApiException("网络请求失败，请检查网络后重试")
                if (attempt == 2) throw ApiException("网络请求失败，请检查网络后重试")
            } finally {
                conn?.disconnect()
            }
            kotlinx.coroutines.delay(400)
        }
        throw lastError ?: ApiException("请求失败")
    }

    private fun parse(raw: String): JSONObject {
        val start = raw.indexOf('{')
        if (start < 0) throw ApiException("接口返回内容异常")
        var depth = 0
        var end = raw.length
        for (i in start until raw.length) {
            when (raw[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i + 1
                        break
                    }
                }
            }
        }
        val env = JSONObject(raw.substring(start, end))
        val data = env.optJSONObject("jsonr")?.optJSONObject("data")
            ?: env.optJSONObject("data")
            ?: env
        val encrypted = data.optString("encryptResult")
        return if (encrypted.isNotEmpty()) JSONObject(decrypt(encrypted)) else data
    }

    private fun decrypt(cipherText: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(AES_KEY.toByteArray(Charsets.UTF_8), "AES"),
        )
        val plain = cipher.doFinal(Base64.decode(cipherText, Base64.DEFAULT))
        return String(plain, Charsets.UTF_8)
    }

    private fun md5(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
