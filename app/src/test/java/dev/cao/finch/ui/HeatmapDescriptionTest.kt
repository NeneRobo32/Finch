package dev.cao.finch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HeatmapDescriptionTest {

    @Test
    fun `热力格读屏文案带日期与时长`() {
        assertEquals("5日，1小时20分", heatmapDayDescription(5, 80L * 60_000L))
        assertEquals("5日，45分钟", heatmapDayDescription(5, 45L * 60_000L))
        assertEquals("5日，2小时", heatmapDayDescription(5, 120L * 60_000L))
    }

    @Test
    fun `没有记录的日期明确说明空值`() {
        assertEquals("5日，没有游玩记录", heatmapDayDescription(5, 0L))
        assertEquals("5日，不到1分钟", heatmapDayDescription(5, 30_000L))
    }
}
