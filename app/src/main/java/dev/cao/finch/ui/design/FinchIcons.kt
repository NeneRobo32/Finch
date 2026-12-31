package dev.cao.finch.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Finch 自绘线性图标（v0.38）：
 * 24×24 画布、等宽圆头描边，未选中 1.7、选中加粗到 2.2——比 Material 的实心块面更轻、更像手绘线稿。
 * 底栏五个 tab 使用它；圆角端点与连续曲率圆角、玻璃描边是同一套语言。
 */
private fun lineIcon(name: String, weight: Float, vararg paths: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = weight,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

object FinchIcons {
    private const val OUTLINE = 1.7f
    private const val SELECTED = 2.15f

    private val house = arrayOf(
        "M15 21v-8a1 1 0 0 0 -1 -1h-4a1 1 0 0 0 -1 1v8",
        "M3 10a2 2 0 0 1 0.709 -1.528l7 -6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2z",
    )
    private val calendar = arrayOf(
        "M8 2v3",
        "M16 2v3",
        "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z",
        "M3 9h18",
        "M8 13h0.01",
        "M12 13h0.01",
        "M16 13h0.01",
        "M8 17h0.01",
        "M12 17h0.01",
        "M16 17h0.01",
    )
    private val history = arrayOf(
        "M12 6v6l2.229 1.114",
        "M18 15v6",
        "m21 18 -3 -3 -3 3",
        "M21.92 13.265a10 10 0 1 0 -8.073 8.565",
    )
    private val chart = arrayOf(
        "M3 3v16a2 2 0 0 0 2 2h16",
        "M18 17V9",
        "M13 17V5",
        "M8 17v-3",
    )
    private val sliders = arrayOf(
        "M10 5H3",
        "M12 19H3",
        "M14 3v4",
        "M16 17v4",
        "M21 12h-9",
        "M21 19h-5",
        "M21 5h-7",
        "M8 10v4",
        "M8 12H3",
    )

    val Home: ImageVector = lineIcon("FinchHome", OUTLINE, *house)
    val HomeSelected: ImageVector = lineIcon("FinchHomeSelected", SELECTED, *house)
    val Calendar: ImageVector = lineIcon("FinchCalendar", OUTLINE, *calendar)
    val CalendarSelected: ImageVector = lineIcon("FinchCalendarSelected", SELECTED, *calendar)
    val History: ImageVector = lineIcon("FinchHistory", OUTLINE, *history)
    val HistorySelected: ImageVector = lineIcon("FinchHistorySelected", SELECTED, *history)
    val Chart: ImageVector = lineIcon("FinchChart", OUTLINE, *chart)
    val ChartSelected: ImageVector = lineIcon("FinchChartSelected", SELECTED, *chart)
    val Settings: ImageVector = lineIcon("FinchSettings", OUTLINE, *sliders)
    val SettingsSelected: ImageVector = lineIcon("FinchSettingsSelected", SELECTED, *sliders)
}
