package dev.cao.finch.ui.design

import kotlin.math.roundToInt

/**
 * 动画速度档位（设置 → 实验性功能 → 动画速度）。
 *
 * 之前全 App 的动效没有统一口径：设置页折叠展开是 480 刚度弹簧 + 160ms 淡入（铺得开、
 * 看得清），而页面转场、卡片淡出、按压回弹散落着 90ms / 120ms / 130ms 的字面量，
 * 于是「只有设置页的展开好看，别的都一晃就没了」。
 *
 * 现在只有两个档位，而档位**只定义一个倍率**：[timeScale]。所有动效时长都从
 * [FinchMotion] 的基准毫秒表乘这个倍率得到，所以同一档位内视觉节奏一致，
 * 换档位就是整体快慢，不会出现「有的块没跟上」。
 *
 * @param label 设置页展示名
 * @param description 一句话说明手感
 * @param timeScale 相对基准时长的倍率（1.0 = 基准，越小越快）
 */
enum class FinchAnimationSpeed(
    val label: String,
    val description: String,
    val timeScale: Float,
) {
    /** 默认：慢一档，卡片像被「放」到页面上，转场有余量看清去向 */
    ELEGANT("优雅", "慢一档，展开与转场都看得清", 1f),

    /** 快一档：反馈几乎立刻到位，适合熟练操作或低端机 */
    FAST("快速", "快一档，点了就到位", 0.6f),
    ;

    /** 落盘用的稳定 key（不要用 ordinal / name，改名会丢用户设置） */
    val persistKey: String
        get() = when (this) {
            ELEGANT -> "elegant"
            FAST -> "fast"
        }

    companion object {
        /** 读到未知值（老库、脏数据）一律回落默认档，不抛异常 */
        fun fromPersist(value: String?): FinchAnimationSpeed =
            entries.firstOrNull { it.persistKey == value } ?: ELEGANT
    }
}

/**
 * 唯一换算入口：基准毫秒 × 档位倍率，四舍五入并兜底到 [MIN_MOTION_MS]。
 * 纯函数，可在 JVM 单测里直接断言（不依赖 Compose）。
 */
fun scaledMillis(baseMs: Int, speed: FinchAnimationSpeed): Int {
    val scaled = (baseMs * speed.timeScale).roundToInt()
    return scaled.coerceAtLeast(MIN_MOTION_MS)
}

/** 最短动效时长：再快也要有一帧可见的变化，0ms 等于「瞬移」 */
const val MIN_MOTION_MS: Int = 40
