package dev.cao.finch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 时长目标输入校验：非数字不能静默清空旧目标。 */
class GoalHoursInputTest {

    @Test
    fun `留空和零表示不设目标`() {
        assertEquals(0L, parseGoalHoursInput(""))
        assertEquals(0L, parseGoalHoursInput("   "))
        assertEquals(0L, parseGoalHoursInput("0"))
    }

    @Test
    fun `整数小时换算为分钟`() {
        assertEquals(2400L, parseGoalHoursInput("40"))
        assertEquals(7500L, parseGoalHoursInput("125"))
    }

    @Test
    fun `非数字负数小数和溢出返回空而不是零`() {
        assertNull(parseGoalHoursInput("abc"))
        assertNull(parseGoalHoursInput("-1"))
        assertNull(parseGoalHoursInput("12.5"))
        assertNull(parseGoalHoursInput("999999999999999999999"))
        assertNull(parseGoalHoursInput((Long.MAX_VALUE / 60L + 1L).toString()))
    }
}
