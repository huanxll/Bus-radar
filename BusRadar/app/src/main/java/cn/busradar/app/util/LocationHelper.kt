package cn.busradar.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import cn.busradar.app.data.LatLng
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 定位：只用系统 LocationManager，避免依赖 Google Play 服务（国内机型多数没有 GMS）。
 * 返回 WGS84 坐标，与车来了接口的 gpstype=wgs 一致。
 */
class LocationHelper(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun manager(): LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    @SuppressLint("MissingPermission")
    fun lastKnown(): LatLng? {
        if (!hasPermission()) return null
        val lm = manager() ?: return null
        var best: Location? = null
        for (provider in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )) {
            val l = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || l.time > best.time) best = l
        }
        return best?.let { LatLng(it.latitude, it.longitude) }
    }

    /** 先取缓存，缓存过旧则发起一次定位请求，最多等 8 秒 */
    @SuppressLint("MissingPermission")
    suspend fun current(): LatLng? {
        if (!hasPermission()) return null
        val cached = lastKnown()
        if (cached != null) {
            val lm = manager() ?: return cached
            val freshest = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
            if (freshest != null && System.currentTimeMillis() - freshest.time < 5 * 60 * 1000L) {
                return cached
            }
        }
        return withTimeoutOrNull(9000) {
            suspendCancellableCoroutine { cont ->
                val lm = manager()
                if (lm == null) {
                    cont.resume(null)
                    return@suspendCancellableCoroutine
                }
                val provider = when {
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                    else -> null
                }
                if (provider == null) {
                    cont.resume(cached)
                    return@suspendCancellableCoroutine
                }
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (cont.isActive) cont.resume(LatLng(location.latitude, location.longitude))
                        runCatching { lm.removeUpdates(this) }
                    }

                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                runCatching { lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper()) }
                cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
            }
        } ?: cached
    }
}
