package com.shunkan.app.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import com.shunkan.app.domain.StrokeEvaluator
import com.shunkan.app.domain.SvgPathSampler

@Composable
fun AnimatedKanjiStrokes(
    character: String,
    strokeData: List<String>,
    modifier: Modifier = Modifier,
    strokeColor: Color = Color.White,
    guideColor: Color = Color(0xFF282828),
    numberColor: Color = Color(0xFF8FB996),
    animate: Boolean = true,
    loop: Boolean = false,
    replayTrigger: Int = 0,
    showStrokeNumbers: Boolean = false
) {
    if (strokeData.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = character,
                color = strokeColor,
                fontSize = 96.sp,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    val rawPaths = remember(character, strokeData) {
        strokeData.mapNotNull { d ->
            runCatching { PathParser.createPathFromPathData(d) }.getOrNull()
        }
    }

    val startPoints = remember(character, strokeData) {
        strokeData.map { d -> SvgPathSampler.sample(d, pointsPerSegment = 2).firstOrNull() }
    }

    val progress = remember(character, animate) {
        Animatable(if (animate) 0f else 1f)
    }

    LaunchedEffect(character, strokeData, animate, loop, replayTrigger) {
        if (!animate) {
            progress.snapTo(1f)
        } else {
            val duration = (strokeData.size * 700).coerceAtLeast(1000)
            do {
                progress.snapTo(0f)
                delay(250L)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = duration, easing = LinearEasing)
                )
                if (loop) {
                    delay(1000L)
                }
            } while (loop && isActive)
        }
    }

    val strokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val guidePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val numberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
    }
    val partialPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }
    val matrix = remember { Matrix() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val boxSize = minOf(size.width, size.height)
        if (boxSize <= 0f || rawPaths.isEmpty()) return@Canvas

        val offsetX = (size.width - boxSize) / 2f
        val offsetY = (size.height - boxSize) / 2f
        val scale = boxSize / StrokeEvaluator.VIEWBOX_SIZE
        val strokeWidth = boxSize * 0.058f

        matrix.reset()
        matrix.setScale(scale, scale)
        matrix.postTranslate(offsetX, offsetY)

        strokePaint.color = strokeColor.toArgb()
        strokePaint.strokeWidth = strokeWidth
        guidePaint.color = guideColor.toArgb()
        guidePaint.strokeWidth = strokeWidth

        val currentProgress = progress.value.coerceIn(0f, 1f)

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas

            // Faint ghost strokes behind animation
            if (currentProgress < 1f) {
                for (raw in rawPaths) {
                    val transformed = Path(raw).apply { transform(matrix) }
                    nativeCanvas.drawPath(transformed, guidePaint)
                }
            }

            if (currentProgress >= 1f) {
                for (raw in rawPaths) {
                    val transformed = Path(raw).apply { transform(matrix) }
                    nativeCanvas.drawPath(transformed, strokePaint)
                }
            } else {
                val total = rawPaths.size
                val scaled = currentProgress * total
                val activeIdx = scaled.toInt().coerceIn(0, total - 1)
                val activeFraction = (scaled - activeIdx).coerceIn(0f, 1f)

                for (i in 0 until activeIdx) {
                    val transformed = Path(rawPaths[i]).apply { transform(matrix) }
                    nativeCanvas.drawPath(transformed, strokePaint)
                }

                val activePath = Path(rawPaths[activeIdx]).apply { transform(matrix) }
                pathMeasure.setPath(activePath, false)
                partialPath.reset()
                val len = pathMeasure.length
                if (len > 0f) {
                    pathMeasure.getSegment(0f, len * activeFraction, partialPath, true)
                    nativeCanvas.drawPath(partialPath, strokePaint)
                }
            }

            if (showStrokeNumbers) {
                numberPaint.color = numberColor.toArgb()
                numberPaint.textSize = (boxSize * 0.055f).coerceAtLeast(18f)
                startPoints.forEachIndexed { idx, pt ->
                    if (pt != null) {
                        val px = offsetX + pt.x * scale
                        val py = (offsetY + pt.y * scale - boxSize * 0.025f).coerceAtLeast(numberPaint.textSize)
                        nativeCanvas.drawText("${idx + 1}", px, py, numberPaint)
                    }
                }
            }
        }
    }
}
