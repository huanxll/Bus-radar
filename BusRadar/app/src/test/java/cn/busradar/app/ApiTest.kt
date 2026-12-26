package cn.busradar.app

import cn.busradar.app.data.Repo
import cn.busradar.app.util.Fmt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 真实调用车来了接口，验证签名/解密/解析链路 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ApiTest {

    @Test
    fun nearbyAndLineDetail() = runBlocking {
        Repo.init(org.robolectric.RuntimeEnvironment.getApplication())
        Repo.cityId = "031"
        val stops = Repo.nearby(34.4143, 115.6564)
        println("nearby stops=" + stops.size)
        assertTrue("附近站点为空", stops.isNotEmpty())
        val firstLine = stops.firstOrNull { it.lines.isNotEmpty() }?.lines?.first()
        assertTrue("没有线路数据", firstLine != null)
        println("line=" + firstLine!!.name + " eta=" + firstLine.bestBus()?.let { Fmt.eta(it.travelTime) })

        val detail = Repo.lineDetail(firstLine.lineId)
        println("stations=" + detail.stations.size + " buses=" + detail.buses.size)
        assertTrue("线路站点为空", detail.stations.isNotEmpty())

        val search = Repo.search("火车站")
        println("search lines=" + search.lines.size + " stations=" + search.stations.size)
        assertTrue("搜索无结果", search.lines.isNotEmpty() || search.stations.isNotEmpty())

        val city = Repo.detectCity(34.4143, 115.6564)
        println("detected city=" + city?.name)
        assertTrue("城市识别失败", city != null)
    }
}

/** 站点看板：验证每辆车带距离与剩余站数 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StopBoardTest {

    @Test
    fun stopBoardHasTwoBusesWithDistance() = runBlocking {
        Repo.init(org.robolectric.RuntimeEnvironment.getApplication())
        Repo.cityId = "031"
        val stations = Repo.stopDetail("031", "6d2c72dd36004ad8880e1f166fa3fdd9", "")
        assertTrue("站点未返回任何线路", stations.any { it.lines.isNotEmpty() })
        val line = stations.flatMap { it.lines }.firstOrNull { it.sortedBuses().isNotEmpty() }
        if (line == null) {
            println("当前该站无在线车辆（可能已收班），跳过车辆字段断言")
            return@runBlocking
        }
        val buses = line!!.sortedBuses()
        println("line=" + line.name + " target=" + line.targetOrder)
        buses.take(3).forEach {
            println("  bus=" + it.busId + " dist=" + it.distanceToDest + " left=" + (line.targetOrder - it.order) + " eta=" + Fmt.eta(it.travelTime))
        }
        assertTrue("距离字段缺失", buses.any { it.distanceToDest > 0 })
        assertTrue("应能取到至少两辆车", buses.size >= 2)
    }

    @Test
    fun stationBoardMatchesLineId() = runBlocking {
        Repo.init(org.robolectric.RuntimeEnvironment.getApplication())
        Repo.cityId = "031"
        val line = Repo.lineDetail("370126457734", null, null, "031")
        val st = line.stations.first { it.sn == "市委路口" }
        val stops = Repo.stopDetail("031", st.physicalStId, st.namesakeStId)
        val hit = stops.flatMap { it.lines }.firstOrNull { it.lineId == "370126457734" }
        assertTrue("站点看板未匹配到本线路", hit != null)
        println("expand@${st.sn} order=${st.order} match=${hit!!.name} buses=${hit.buses.size}")
        hit.sortedBuses().take(2).forEach {
            println("  " + it.busId + " dist=" + it.distanceToDest + " eta=" + it.travelTime + " left=" + Fmt.stationsLeft(it, st.order))
        }
    }
}
