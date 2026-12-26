package cn.busradar.app

import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import cn.busradar.app.ui.CityPickerActivity
import cn.busradar.app.ui.LineDetailActivity
import cn.busradar.app.ui.MainActivity
import cn.busradar.app.ui.SearchActivity
import cn.busradar.app.ui.StopDetailActivity
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SmokeTest {

    @Test
    fun mainActivityInflates() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity.findViewById<TextView>(R.id.tvCity))
        assertNotNull(activity.findViewById<android.view.View>(R.id.bottomNav))
    }

    @Test
    fun searchActivityInflates() {
        val activity = Robolectric.buildActivity(SearchActivity::class.java).setup().get()
        assertNotNull(activity.findViewById<android.view.View>(R.id.etSearch))
    }

    @Test
    fun cityPickerInflates() {
        val activity = Robolectric.buildActivity(CityPickerActivity::class.java).setup().get()
        assertNotNull(activity.findViewById<android.view.View>(R.id.rvCity))
    }

    @Test
    fun lineDetailInflates() {
        val intent = android.content.Intent(
            org.robolectric.RuntimeEnvironment.getApplication(),
            LineDetailActivity::class.java,
        ).putExtra(LineDetailActivity.EXTRA_LINE_ID, "370126457734")
            .putExtra(LineDetailActivity.EXTRA_LINE_NAME, "16路")
        val activity = Robolectric.buildActivity(LineDetailActivity::class.java, intent).setup().get()
        assertNotNull(activity.findViewById<android.view.View>(R.id.tvLineTitle))
    }

    @Test
    fun stopDetailInflates() {
        val intent = android.content.Intent(
            org.robolectric.RuntimeEnvironment.getApplication(),
            StopDetailActivity::class.java,
        ).putExtra(StopDetailActivity.EXTRA_PHY_ID, "6d2c72dd36004ad8880e1f166fa3fdd9")
            .putExtra(StopDetailActivity.EXTRA_STOP_NAME, "市委路口")
        val activity = Robolectric.buildActivity(StopDetailActivity::class.java, intent).setup().get()
        assertNotNull(activity.findViewById<android.view.View>(R.id.rvLines))
    }

    @Test
    fun stationRowSupportsExpandPanel() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val inflater = android.view.LayoutInflater.from(activity)
        val row = inflater.inflate(R.layout.item_station, null, false)
        assertNotNull(row.findViewById<android.view.View>(R.id.rowHeader))
        assertNotNull(row.findViewById<android.view.View>(R.id.btnBell))
        assertNotNull(row.findViewById<android.view.View>(R.id.panelDetail))
        val rows = row.findViewById<android.widget.LinearLayout>(R.id.llBoardRows)
        val bus = cn.busradar.app.databinding.ItemBusDetailBinding.inflate(inflater, rows, false)
        bus.tvBusName.text = "豫ND7583"
        bus.tvBusMeta.text = "距本站 684 米"
        bus.tvBusEta.text = "2分钟"
        rows.addView(bus.root)
        assertNotNull(bus.tvBusEta.text)
    }
}
