package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class SnowFlakeSeed(
    val xFraction: Float,
    val yOffset: Float,
    val speedFactor: Float,
    val radiusDp: Float,
    val alpha: Float,
    val swayAmplitudeDp: Float,
    val swayPhase: Float
)

private val PRECOMPUTED_FLAKES: List<SnowFlakeSeed> = run {
    val rng = Random(2026)
    List(22) {
        SnowFlakeSeed(
            xFraction = rng.nextFloat(),
            yOffset = rng.nextFloat(),
            speedFactor = 0.018f + rng.nextFloat() * 0.022f,
            radiusDp = 1.1f + rng.nextFloat() * 1.9f,
            alpha = 0.14f + rng.nextFloat() * 0.30f,
            swayAmplitudeDp = 6f + rng.nextFloat() * 12f,
            swayPhase = rng.nextFloat() * (2f * PI.toFloat())
        )
    }
}

/**
 * Ultra-lightweight snowfall Canvas:
 * - Zero per-frame allocations
 * - Pauses automatically when lifecycle is not RESUMED
 * - Only 22 soft flakes so GPU/CPU load remains negligible
 */
@Composable
fun WinterSnowfallOverlay(
    flakeColor: Color,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var timeSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastNanos == 0L) {
                        lastNanos = frameNanos
                    } else {
                        val deltaMs = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(0L, 64L)
                        lastNanos = frameNanos
                        timeSeconds += deltaMs
                    }
                }
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = timeSeconds / 1000f

        for (i in PRECOMPUTED_FLAKES.indices) {
            val f = PRECOMPUTED_FLAKES[i]
            val yFrac = (f.yOffset + t * f.speedFactor) % 1.04f - 0.02f
            val swayPx = sin(t * 0.9f + f.swayPhase) * f.swayAmplitudeDp.dp.toPx()
            val x = (f.xFraction * w + swayPx).coerceIn(0f, w)
            val y = yFrac * h
            drawCircle(
                color = flakeColor.copy(alpha = f.alpha),
                radius = f.radiusDp.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

/**
 * Cached winter frost & snowflake crystal surface texture.
 * Geometry and dots are calculated once per size change via drawWithCache.
 */
fun Modifier.frostedSnowTexture(
    frostColor: Color,
    accentColor: Color,
    drawCrystal: Boolean = true
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    val dustRng = Random(1231)
    val dustPoints = List(16) {
        Triple(
            dustRng.nextFloat() * w,
            dustRng.nextFloat() * (h * 0.42f).coerceAtLeast(1f),
            (0.8f + dustRng.nextFloat() * 1.4f).dp.toPx()
        )
    }

    val topFrostBrush = Brush.verticalGradient(
        colors = listOf(
            frostColor.copy(alpha = 0.08f),
            Color.Transparent
        ),
        startY = 0f,
        endY = (h * 0.5f).coerceAtLeast(1f)
    )

    val cornerGlowBrush = Brush.radialGradient(
        colors = listOf(
            accentColor.copy(alpha = 0.09f),
            Color.Transparent
        ),
        center = Offset(w * 0.92f, h * 0.14f),
        radius = (w.coerceAtLeast(h) * 0.55f).coerceAtLeast(1f)
    )

    val crystalCenter = Offset(w - 22.dp.toPx(), 22.dp.toPx())
    val armLen = 13.dp.toPx()
    val strokePx = 1.2.dp.toPx()

    onDrawBehind {
        drawRect(brush = topFrostBrush)
        drawRect(brush = cornerGlowBrush)
        for ((dx, dy, dr) in dustPoints) {
            drawCircle(
                color = frostColor.copy(alpha = 0.14f),
                radius = dr,
                center = Offset(dx, dy)
            )
        }
        if (drawCrystal && w > 64.dp.toPx() && h > 48.dp.toPx()) {
            val crystalTint = frostColor.copy(alpha = 0.14f)
            for (k in 0 until 6) {
                val angle = (k * 60f) * (PI.toFloat() / 180f)
                val endX = crystalCenter.x + cos(angle) * armLen
                val endY = crystalCenter.y + sin(angle) * armLen
                drawLine(
                    color = crystalTint,
                    start = crystalCenter,
                    end = Offset(endX, endY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                val midX = crystalCenter.x + cos(angle) * (armLen * 0.62f)
                val midY = crystalCenter.y + sin(angle) * (armLen * 0.62f)
                val branchLen = armLen * 0.32f
                val leftAngle = angle - 0.6f
                val rightAngle = angle + 0.6f
                drawLine(
                    color = crystalTint,
                    start = Offset(midX, midY),
                    end = Offset(midX + cos(leftAngle) * branchLen, midY + sin(leftAngle) * branchLen),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = crystalTint,
                    start = Offset(midX, midY),
                    end = Offset(midX + cos(rightAngle) * branchLen, midY + sin(rightAngle) * branchLen),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
