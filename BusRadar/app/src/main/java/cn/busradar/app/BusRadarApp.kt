package cn.busradar.app

import android.app.Application
import cn.busradar.app.data.Repo

class BusRadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
    }
}
