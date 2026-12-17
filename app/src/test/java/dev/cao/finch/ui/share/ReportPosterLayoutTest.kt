package dev.cao.finch.ui.share

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 月视图热力的网格几何回归：曾经只按宽度算格边长，导致 6 行里只画得下第 1 行。 */
class ReportPosterLayoutTest {

    @Test
    fun `月热力格同时受宽高约束_六行都能放下`() {
        val cell = ReportPoster.monthHeatmapCellSize(areaWidth = 936f, areaHeight = 210f)
        val expected = (210f - 10f * 5) / 6f
        assertEquals(expected, cell, 0.001f)
        assertTrue(cell * 7 + 10f * 6 <= 936f + 0.01f)
    }

    @Test
    fun `一年十二个月的月历都落在热力区域内`() {
        val areaHeight = 210f
        val gap = 10f
        val cell = ReportPoster.monthHeatmapCellSize(areaWidth = 936f, areaHeight = areaHeight)
        for (year in 2025..2030) {
            for (month in 1..12) {
                val ym = YearMonth.of(year, month)
                val lead = (ym.atDay(1).dayOfWeek.value + 6) % 7
                val rows = (lead + ym.lengthOfMonth() + 6) / 7
                val bottom = rows * cell + (rows - 1) * gap
                assertTrue("$ym 有 $rows 行，底边 $bottom 超出 $areaHeight", bottom <= areaHeight + 0.01f)
            }
        }
    }

    @Test
    fun `窄区域按宽度约束格边长`() {
        val cell = ReportPoster.monthHeatmapCellSize(areaWidth = 100f, areaHeight = 210f)
        assertEquals((100f - 10f * 6) / 7f, cell, 0.001f)
    }
}
