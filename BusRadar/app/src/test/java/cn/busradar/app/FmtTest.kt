package cn.busradar.app

import cn.busradar.app.util.Fmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FmtTest {

    @Test
    fun upstreamTimeWins() {
        assertEquals("8分钟" to false, Fmt.etaDisplay(468, 2502))
        assertEquals("即将到站" to false, Fmt.etaDisplay(45, 300))
        assertEquals("3分钟" to false, Fmt.etaDisplay(-1, 900, 200))
    }

    @Test
    fun unknownTimeFallsBackToDistance() {
        val (text, estimated) = Fmt.etaDisplay(-1, 7505, -1)
        assertTrue("应标记为估算", estimated)
        assertEquals("≈24分钟", text)
    }

    @Test
    fun noDataStaysUnknown() {
        assertEquals("时间未知" to false, Fmt.etaDisplay(-1, 0))
        assertFalse(Fmt.etaDisplay(-1, 0).second)
    }
}
