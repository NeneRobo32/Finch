package dev.cao.finch.ui.gamedetail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** HLTB 主线小时输入支持小数，不再把半小时截成整小时。 */
class HltbHoursInputTest {

    @Test
    fun `分钟转小时文本去尾零`() {
        assertEquals("", formatHltbHours(0))
        assertEquals("20", formatHltbHours(1200))
        assertEquals("6.75", formatHltbHours(405))
        assertEquals("0.5", formatHltbHours(30))
    }

    @Test
    fun `输入过滤只留数字和一个小数点`() {
        assertEquals("40.5", filterHltbHoursInput("40.5"))
        assertEquals("40.5", filterHltbHoursInput("4a0.5x"))
        assertEquals("1.23", filterHltbHoursInput("1.2.3"))
        assertEquals("1234", filterHltbHoursInput("123456"))
        assertEquals(".5", filterHltbHoursInput(".5"))
        assertEquals("", filterHltbHoursInput("abc"))
    }

    @Test
    fun `小数小时四舍五入到分钟`() {
        assertEquals(2400L, parseHltbHoursToMinutes("40"))
        assertEquals(2430L, parseHltbHoursToMinutes("40.5"))
        assertEquals(2400L, parseHltbHoursToMinutes("40."))
        assertEquals(30L, parseHltbHoursToMinutes("0.5"))
        assertEquals(1L, parseHltbHoursToMinutes("0.01"))
    }

    @Test
    fun `空串零和非法文本解析为空`() {
        assertNull(parseHltbHoursToMinutes(""))
        assertNull(parseHltbHoursToMinutes("abc"))
        assertNull(parseHltbHoursToMinutes("0"))
        assertNull(parseHltbHoursToMinutes("."))
        assertNull(parseHltbHoursToMinutes("-2"))
    }
}
