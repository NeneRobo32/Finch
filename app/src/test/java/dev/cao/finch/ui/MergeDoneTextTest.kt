package dev.cao.finch.ui

import dev.cao.finch.data.MergeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并结果文案的纯函数测试（v0.30）。
 *
 * 文案容易写成「看着挺充实」但其实在凑数：把「匹配上但字段没变」的行也算进去、
 * 或者把「跳过」说成「已合并」。这里锁住两条口径：
 * 1. 一件都没写进库时，明确说「没有新增」，不许装作合并成功；
 * 2. 「跳过」只作为补充说明出现，不算成绩。
 */
class MergeDoneTextTest {

    @Test
    fun `全部匹配零写入时说明没有新增`() {
        val text = mergeDoneText(
            MergeReport(gamesMatched = 12, sessionsSkipped = 40),
        )
        assertTrue(text.contains("没有新增"))
        assertTrue(text.contains("12"))
        // 不能出现「已合并」这种让人误以为补了数据的说法
        assertTrue(!text.startsWith("已合并"))
    }

    @Test
    fun `新增游戏与补入记录都写进文案`() {
        val text = mergeDoneText(
            MergeReport(gamesAdded = 3, sessionsAdded = 25),
        )
        assertTrue(text.startsWith("已合并"))
        assertTrue(text.contains("新增 3 款游戏"))
        assertTrue(text.contains("补入 25 条记录"))
    }

    @Test
    fun `更新编辑单独成句`() {
        val text = mergeDoneText(MergeReport(gamesUpdated = 4))
        assertTrue(text.contains("更新 4 款资料"))
    }

    @Test
    fun `跳过记录作为补充说明且不算进行数`() {
        val report = MergeReport(gamesAdded = 1, sessionsAdded = 5, sessionsSkipped = 9)
        assertEquals(6, report.rowsWritten)
        val text = mergeDoneText(report)
        assertTrue(text.contains("9 条记录本地已有，跳过"))
    }

    @Test
    fun `平台快照与关注分别列出`() {
        val text = mergeDoneText(
            MergeReport(snapshotsMerged = 2, followsAdded = 3),
        )
        assertTrue(text.contains("2 份平台快照"))
        assertTrue(text.contains("3 个关注"))
    }

    @Test
    fun `rowsWritten只算五类实际写入`() {
        assertEquals(0, MergeReport().rowsWritten)
        assertEquals(6, MergeReport(gamesAdded = 1, gamesUpdated = 2, sessionsAdded = 3).rowsWritten)
    }
}
