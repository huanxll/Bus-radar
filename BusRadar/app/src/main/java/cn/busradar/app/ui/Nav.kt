package cn.busradar.app.ui

import android.content.Context
import android.content.Intent

object Nav {

    fun line(context: Context, lineId: String, name: String, cityId: String = "") {
        context.startActivity(
            Intent(context, LineDetailActivity::class.java)
                .putExtra(LineDetailActivity.EXTRA_LINE_ID, lineId)
                .putExtra(LineDetailActivity.EXTRA_LINE_NAME, name)
                .putExtra(LineDetailActivity.EXTRA_CITY_ID, cityId),
        )
    }

    fun stop(
        context: Context,
        physicalStId: String,
        namesakeStId: String,
        sId: String,
        name: String,
        lat: Double = 0.0,
        lng: Double = 0.0,
        cityId: String = "",
    ) {
        context.startActivity(
            Intent(context, StopDetailActivity::class.java)
                .putExtra(StopDetailActivity.EXTRA_PHY_ID, physicalStId)
                .putExtra(StopDetailActivity.EXTRA_NAMESAKE_ID, namesakeStId)
                .putExtra(StopDetailActivity.EXTRA_SID, sId)
                .putExtra(StopDetailActivity.EXTRA_STOP_NAME, name)
                .putExtra(StopDetailActivity.EXTRA_LAT, lat)
                .putExtra(StopDetailActivity.EXTRA_LNG, lng)
                .putExtra(StopDetailActivity.EXTRA_CITY_ID, cityId),
        )
    }
}
