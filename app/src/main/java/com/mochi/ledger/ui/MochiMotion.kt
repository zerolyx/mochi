package com.mochi.ledger.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 全应用统一的动效语汇：一套弹簧参数、一个入场节奏、一个按压反馈。
 * 共享动效参数，位移和透明度在绘制阶段消费，不触发布局。
 */
object MochiMotion {

    /** 大块内容的轻柔入场，几乎不回弹，避免抖动。 */
    fun <T> gentle(): SpringSpec<T> =
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)

    /** Q 弹：阻尼低、刚度高，会轻微过冲再回落。用于标签切换、选中态。 */
    fun <T> bouncy(): SpringSpec<T> =
        spring(dampingRatio = 0.58f, stiffness = 520f)

    /** 主导航的轻位移遵守设计稿给出的 160–220ms 节奏。 */
    fun <T> pageSlide(): TweenSpec<T> =
        tween(durationMillis = slowMillis, easing = EnterEase)


    // ── 时长令牌 ────────────────────────────────────────────────
    // 之前 460/260/220/180/170/160/150/140/120/100 散在 8 个文件里，改一处得全局搜。
    // 现在只留四个档位，含义固定，新动画一律从这里取。

    /** 点按反馈、小图标淡入：快到几乎察觉不到。 */
    const val fastMillis = 140

    /** 常规内容切换（卡片进出、弹层淡入）。 */
    const val standardMillis = 200

    /** 主导航与大块内容过渡。 */
    const val slowMillis = 220

    /** 开屏品牌描线预算；内容未就绪时由页面状态决定停留，不额外重复等待。 */
    const val sceneMillis = 260

    // ── 曲线令牌 ────────────────────────────────────────────────
    // 入场先快后慢（像纸落定）；出场直接加速离开。全应用只这两条。

    val EnterEase = CubicBezierEasing(.20f, .85f, .25f, 1f)
    val ExitEase = CubicBezierEasing(.40f, .00f, .90f, .55f)

    /**
     * 按系统「动画时长缩放」折算实际时长：关掉动画时统一 0，
     * 动画代码不用改就能整体静音。
     */
    fun millis(baseMillis: Int, animationsOn: Boolean): Int =
        if (animationsOn) baseMillis.coerceAtLeast(0) else 0

    /** 入场：先快后慢，末尾不"刹停"。 */
    fun <T> enter(durationMillis: Int = standardMillis, animationsOn: Boolean = true): TweenSpec<T> =
        tween(durationMillis = millis(durationMillis, animationsOn), easing = EnterEase)

    /** 出场：干脆离开，不拖泥带水。 */
    fun <T> exit(durationMillis: Int = fastMillis, animationsOn: Boolean = true): TweenSpec<T> =
        tween(durationMillis = millis(durationMillis, animationsOn), easing = ExitEase)
}

/** 系统把动画倍率设为 0 时，所有装饰性动画直接落位。 */
internal val LocalMochiAnimations = compositionLocalOf<Boolean?> { null }

@Composable
fun animationsEnabled(): Boolean {
    LocalMochiAnimations.current?.let { return it }
    val context = LocalContext.current.applicationContext
    val enabled = remember(context) { mutableStateOf(readAnimationsEnabled(context)) }
    DisposableEffect(context, enabled) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled.value = readAnimationsEnabled(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return enabled.value
}

/** 只呈现当前页面，切换时不同时运行两个页面的数据加载或返回处理。 */
@Composable
fun Modifier.mochiPageMotion(
    destination: Any?,
    horizontal: Dp = 0.dp,
    vertical: Dp = 8.dp,
    animateFirst: Boolean = false,
): Modifier {
    val enabled = animationsEnabled()
    var hasPresented by remember { mutableStateOf(false) }
    val motion = remember(destination) {
        Animatable(if (enabled && (hasPresented || animateFirst)) 0f else 1f)
    }
    LaunchedEffect(motion, enabled) {
        hasPresented = true
        if (enabled && motion.value < 1f) {
            motion.animateTo(1f, MochiMotion.enter(MochiMotion.slowMillis))
        } else {
            motion.snapTo(1f)
        }
    }
    if (!enabled) return this
    return graphicsLayer {
        val remaining = 1f - motion.value
        alpha = 1f - .22f * remaining
        translationX = horizontal.toPx() * remaining
        translationY = vertical.toPx() * remaining
    }
}

private fun readAnimationsEnabled(context: Context): Boolean =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

/** 按压态下的轻微回弹缩放；只在绘制层变形，不引发布局。 */
@Composable
fun Modifier.pressScale(interaction: InteractionSource, pressed: Float = 0.965f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val motionOn = animationsEnabled()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = MochiMotion.enter(MochiMotion.fastMillis, animationsOn = motionOn),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 列表/卡片的一次性轻入场。少量错峰保留层次，避免长串内容等待瀑布动画；
 * 用 graphicsLayer 做位移与透明度，避免 animateContentSize 带来的测量开销。
 */
@Composable
fun Modifier.riseIn(visible: Boolean, index: Int = 0, distance: Float = 18f): Modifier {
    val enabled = animationsEnabled()
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (enabled) {
            tween(
                durationMillis = MochiMotion.standardMillis,
                delayMillis = (index * 15).coerceAtMost(40),
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            )
        } else {
            tween(0)
        },
        label = "riseIn",
    )
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * distance
    }
}
