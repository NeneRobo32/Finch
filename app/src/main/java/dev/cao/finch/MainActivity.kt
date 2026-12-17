package dev.cao.finch

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.core.content.ContextCompat
import dev.cao.finch.data.SettingsStore
import dev.cao.finch.ui.FinchAppScaffold
import dev.cao.finch.ui.design.FinchAnimationSpeed
import dev.cao.finch.ui.design.FinchMotion
import dev.cao.finch.ui.theme.BackgroundState
import dev.cao.finch.ui.theme.BackgroundStyle
import dev.cao.finch.ui.theme.FinchTheme
import dev.cao.finch.ui.theme.FinchThemeState
import dev.cao.finch.ui.theme.GlassState
import dev.cao.finch.ui.theme.ThemeMode
import dev.cao.finch.ui.theme.rememberAnimationSpeedState
import dev.cao.finch.ui.theme.rememberBackgroundState
import dev.cao.finch.ui.theme.rememberFinchThemeState
import dev.cao.finch.ui.theme.rememberGlassState
import dev.cao.finch.ui.theme.rememberThemeState
import dev.cao.finch.timer.TimerRecovery
import kotlinx.coroutines.launch

/** 小组件直达游戏详情的一次性事件：token 递增，同一游戏连点也能再次触发。 */
internal data class WidgetTarget(val gameId: Long, val token: Long)

class MainActivity : ComponentActivity() {
    // widget 直达：待打开的游戏详情 id（onNewIntent 更新后触发重组）
    private val widgetTarget = mutableStateOf<WidgetTarget?>(null)
    private var widgetToken = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        val store = (application as FinchApp).settings
        // 动画速度是全局动效口径（FinchMotion 读它换倍率），首帧之前就位，
        // 否则首屏会先按默认「优雅」播一遍再被设置值改掉，看着像抽了一下。
        FinchMotion.current = FinchAnimationSpeed.fromPersist(store.animationSpeed)
        dev.cao.finch.widget.FinchWidgetSync.update(this)
        lifecycleScope.launch {
            TimerRecovery.reconcile(applicationContext, (application as FinchApp).database, store)
        }
        // widget 点击直达游戏详情：读取并消费 extra（消费后进程重建/重组不会反复跳转）；
        // Activity 已存在时走 onNewIntent 分发（addOnNewIntentListener，不覆写 onNewIntent）
        widgetTarget.value = consumeWidgetTarget(intent)
        addOnNewIntentListener { intent -> widgetTarget.value = consumeWidgetTarget(intent) }
        setContent {
            AppRoot(
                store = store,
                initialTarget = widgetTarget.value,
                onInitialTargetConsumed = { widgetTarget.value = null },
            )
        }
    }

    /** 读取并消费 widget 直达 extra；没有 extra 返回 null。每次事件带新 token。 */
    private fun consumeWidgetTarget(intent: Intent?): WidgetTarget? {
        val id = intent?.getLongExtra(EXTRA_GAME_ID, -1L) ?: -1L
        intent?.removeExtra(EXTRA_GAME_ID)
        return id.takeIf { it >= 0 }?.let { WidgetTarget(it, ++widgetToken) }
    }

    companion object {
        /** widget → 游戏详情：要打开的游戏 id（extra key） */
        const val EXTRA_GAME_ID = "dev.cao.finch.EXTRA_GAME_ID"
    }
}

@Composable
@SuppressLint("InlinedApi")
private fun AppRoot(
    store: SettingsStore,
    initialTarget: WidgetTarget? = null,
    onInitialTargetConsumed: () -> Unit = {},
) {
    // 通知运行时权限（Android 13+）：启动时请求一次。不授权则计时常驻通知与发售提醒
    // 在通知栏全部不显示（前台服务通知仅任务管理器可见）。
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val themeState = rememberThemeState(
        current = store.themeMode.toThemeMode(),
        save = { store.themeMode = it },
    )
    val finchThemeState = rememberFinchThemeState(
        current = FinchTheme.fromPersist(store.finchTheme),
        save = { store.finchTheme = it },
    )
    // 实验性「全面玻璃化」：默认关闭，走实色面板；用户在设置里打开后全局切成真玻璃
    val glassState = rememberGlassState(
        current = store.experimentalGlassEnabled,
        save = { store.experimentalGlassEnabled = it },
    )
    // 动画速度（v0.31）：全局口径，落盘后立刻改写 FinchMotion 的倍率
    val animationSpeedState = rememberAnimationSpeedState(
        current = FinchAnimationSpeed.fromPersist(store.animationSpeed),
        save = {
            store.animationSpeed = it.persistKey
            // 写入即生效：FinchMotion 是 snapshot state，所有读过它的界面立即换节奏
            FinchMotion.current = it
        },
    )
    // 背景：玻璃的采样源。默认氛围光，可换成自定义图片或粒子星空
    val backgroundState = rememberBackgroundState(
        currentStyle = BackgroundStyle.fromPersist(store.backgroundStyle),
        currentImage = store.backgroundImagePath,
        saveStyle = { store.backgroundStyle = it },
        saveImage = { store.backgroundImagePath = it },
    )
    val chosenDark = when (themeState.mode) {
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // 粒子星空/深空背景永远是近黑色：浅色文字方案若继续保持深色字，页头和状态栏会读不清。
    // 选这个背景时强制用深色配色，状态栏图标也随之切白。
    val darkTheme = chosenDark || backgroundState.style == BackgroundStyle.PS5
    FinchTheme(
        darkTheme = darkTheme,
        finchTheme = finchThemeState.theme,
        glassEnabled = glassState.enabled,
    ) {
        // 状态栏/导航栏图标跟随应用主题（而不是系统深浅），
        // 否则「浅色主题 + 系统深色」时白字压在浅色氛围背景上不可读
        val view = androidx.compose.ui.platform.LocalView.current
        if (!view.isInEditMode) {
            androidx.compose.runtime.SideEffect {
                val window = (context as? android.app.Activity)?.window ?: return@SideEffect
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
        FinchAppScaffold(
            themeState = themeState,
            finchThemeState = finchThemeState,
            glassState = glassState,
            animationSpeedState = animationSpeedState,
            backgroundState = backgroundState,
            initialGameId = initialTarget?.gameId,
            initialGameToken = initialTarget?.token ?: -1L,
            onInitialGameConsumed = onInitialTargetConsumed,
        )
    }
}

fun String.toThemeMode(): ThemeMode = when (this) {
    "light" -> ThemeMode.LIGHT
    "dark" -> ThemeMode.DARK
    else -> ThemeMode.SYSTEM
}
