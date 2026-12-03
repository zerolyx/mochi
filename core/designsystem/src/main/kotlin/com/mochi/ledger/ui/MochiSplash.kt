package com.mochi.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiFonts

/**
 * 软弧 M 标记。progress < 1 时按路径长度逐段描出，用于开屏动画。
 * v3 的首页与我的页各有一个私有极简标记；开屏这枚保留完整软弧，单独命名避免歧义。
 */
@Composable
private fun SplashArcMark(
    modifier: Modifier = Modifier,
    color: Color = LocalTones.current.pine,
    progress: () -> Float,
    strokeRatio: Float = .085f,
) {
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * .12f, h * .74f)
            cubicTo(w * .16f, h * .38f, w * .27f, h * .24f, w * .39f, h * .40f)
            cubicTo(w * .46f, h * .50f, w * .47f, h * .63f, w * .50f, h * .65f)
            cubicTo(w * .55f, h * .37f, w * .66f, h * .22f, w * .77f, h * .38f)
            cubicTo(w * .87f, h * .51f, w * .86f, h * .65f, w * .88f, h * .75f)
        }
        val stroke = size.minDimension * strokeRatio
        val measure = PathMeasure().apply { setPath(path, false) }
        val segment = Path()
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round)
        onDrawBehind {
            val fraction = progress().coerceIn(0f, 1f)
            if (fraction >= .999f) {
                drawPath(path, color, style = strokeStyle)
            } else if (fraction > 0f) {
                segment.reset()
                measure.getSegment(0f, measure.length * fraction, segment)
                drawPath(segment, color, style = strokeStyle)
            }
        }
    })
}

/**
 * 开屏：纸底 → 软弧 M 描线 → 字标上浮 → 细横线展开 → 交给首页。
 *
 * 描线和字标共用一条时间轴，应用就绪后交接。
 */
@Composable
fun MochiSplash(
    ready: Boolean,
    onFinish: () -> Unit,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val progress = remember { Animatable(if (motionOn) 0f else 1f) }
    var finishRequested by remember { mutableStateOf(false) }
    var animationComplete by remember(motionOn) { mutableStateOf(!motionOn) }
    val finishOnce = {
        if (!finishRequested) {
            finishRequested = true
            onFinish()
        }
    }

    LaunchedEffect(motionOn) {
        if (motionOn && progress.value < 1f) {
            progress.animateTo(1f, MochiMotion.enter(MochiMotion.sceneMillis))
        } else {
            progress.snapTo(1f)
        }
        animationComplete = true
    }
    LaunchedEffect(ready, animationComplete) {
        if (ready && animationComplete) finishOnce()
    }

    val wordAlpha = { ((progress.value - .24f) / .76f).coerceIn(0f, 1f) }
    val tagAlpha = { ((progress.value - .52f) / .48f).coerceIn(0f, 1f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .testTag("mochi_splash"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(bottom = 30.dp)
                .graphicsLayer {
                    // 描线时轻轻收一下，像笔尖落纸的那一点压感，只此一处，不要满地弹簧。
                    val s = if (motionOn) 1.012f - .012f * progress.value else 1f
                    scaleX = s
                    scaleY = s
                },
        ) {
            SplashArcMark(
                modifier = Modifier.size(74.dp),
                color = tones.pine,
                progress = { progress.value },
                strokeRatio = .078f,
            )
            Spacer(Modifier.height(22.dp))
            SplashText(
                "Mochi",
                style = TextStyle(
                    fontFamily = MochiFonts.Serif,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = (-.6).sp,
                ),
                color = tones.ink,
                alpha = wordAlpha,
            )
            Spacer(Modifier.height(9.dp))
            SplashText(
                "糯 记",
                style = TextStyle(
                    fontFamily = MochiFonts.Serif,
                    fontSize = 11.sp,
                    letterSpacing = 5.sp,
                ),
                color = tones.muted,
                alpha = wordAlpha,
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier
                    .height(1.dp)
                    .width(44.dp)
                    // Keep the animated rule out of measurement/layout; only its render layer changes.
                    .graphicsLayer { scaleX = tagAlpha() }
                    .background(tones.coral.copy(alpha = .55f)),
            )
            Spacer(Modifier.height(16.dp))
            SplashText(
                "把日子，慢慢记成账",
                style = TextStyle(
                    fontFamily = MochiFonts.Serif,
                    fontSize = 11.sp,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 2.sp,
                ),
                color = tones.muted,
                alpha = tagAlpha,
            )
        }
    }
}

/** 带透明度与位移的文本，避免为每个字标多开一组动画状态。 */
@Composable
private fun SplashText(
    text: String,
    style: TextStyle,
    color: Color,
    alpha: () -> Float,
) {
    androidx.compose.material3.Text(
        text = text,
        style = style,
        color = color,
        modifier = Modifier.graphicsLayer {
            val reveal = alpha()
            this.alpha = reveal
            translationY = 4.dp.toPx() * (1f - reveal)
        },
    )
}
