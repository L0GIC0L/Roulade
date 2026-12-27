package io.github.l0gic0l.roulade.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.dsp.Spectrum
import io.github.l0gic0l.roulade.ui.motion.decorativeMotion
import kotlin.math.log10
import kotlin.math.max

/**
 * Motion spectrum (log power vs. frequency) with the current band shaded and peaks marked.
 * Tapping the chart reports the tapped frequency. A new spectrum is drawn from left to right, and the band glides to where it is set.
 */
@Composable
fun SpectrumChart(
    spectrum: Spectrum,
    lowHz: Double,
    highHz: Double,
    maxHz: Double,
    onTapFrequency: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp)
    val peakStyle = TextStyle(color = colors.tertiary, fontSize = 11.sp)
    val bottomPad = 18.dp
    val moving = decorativeMotion()
    val drawn = remember(spectrum) { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(drawn) { drawn.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val glide = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val low by animateFloatAsState(lowHz.toFloat(), glide, label = "low")
    val high by animateFloatAsState(highHz.toFloat(), glide, label = "high")
    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .pointerInput(maxHz) {
                detectTapGestures { p -> onTapFrequency((p.x / size.width * maxHz).coerceIn(0.0, maxHz)) }
            },
    ) {
        // Room above the highest peak for its label.
        val headroom = 20.dp.toPx()
        val bottom = size.height - bottomPad.toPx()
        val plotH = bottom - headroom
        fun x(hz: Double) = (hz / maxHz * size.width).toFloat()
        fun y(power: Float): Float {
            val db = log10(max(power, 1e-5f)) // -5 .. 0
            return headroom + plotH * (-db / 5f)
        }

        // Band
        drawRoundRect(
            color = colors.primary.copy(alpha = 0.14f),
            topLeft = Offset(x(low.toDouble()), 0f),
            size = Size(max(2f, x(high.toDouble()) - x(low.toDouble())), bottom),
            cornerRadius = CornerRadius(8.dp.toPx()),
        )
        // Grid: one line per decade of power.
        for (d in 0..5) {
            val gy = headroom + plotH * d / 5f
            drawLine(colors.outlineVariant, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
        }
        // Curve
        val path = Path()
        var started = false
        var lastX = 0f
        for (i in spectrum.frequencies.indices) {
            val f = spectrum.frequencies[i].toDouble()
            if (f > maxHz) break
            val px = x(f)
            val py = y(spectrum.power[i])
            lastX = px
            if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
        }
        val reached = size.width * drawn.value
        clipRect(right = reached) {
            if (started) {
                val area = Path().apply { addPath(path); lineTo(lastX, bottom); lineTo(0f, bottom); close() }
                drawPath(area, Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.28f), colors.primary.copy(alpha = 0.02f)), headroom, bottom))
            }
            drawPath(path, colors.primary, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Peaks
        for (p in spectrum.peaks) {
            val idx = spectrum.frequencies.indexOfFirst { it >= p }.coerceAtLeast(0)
            val c = Offset(x(p.toDouble()), y(spectrum.power[idx]))
            if (c.x > reached) continue
            drawCircle(colors.tertiary, radius = 4.dp.toPx(), center = c)
            val label = measurer.measure("${AnalysisSettings.fmt(p.toDouble())} Hz", peakStyle)
            drawText(
                label,
                topLeft = Offset(
                    (c.x - label.size.width / 2).coerceIn(0f, size.width - label.size.width),
                    max(0f, c.y - label.size.height - 4.dp.toPx()),
                ),
            )
        }
        // Frequency axis labels
        for (k in 0..4) {
            val hz = maxHz * k / 4
            val label = measurer.measure("${AnalysisSettings.fmt(Math.round(hz * 10) / 10.0)}", labelStyle)
            val lx = (x(hz) - label.size.width / 2).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(lx, bottom + 2.dp.toPx()))
        }
    }
}

/** Where the band lies between a tenth of a hertz and [maxHz], the highest frequency the clip can show, on a scale in which every tenfold is as wide. */
@Composable
fun BandStrip(lowHz: Double, highHz: Double, maxHz: Double, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val glide = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val top = max(1.0, maxHz)
    fun at(hz: Double) = (log10(hz.coerceIn(0.1, top) * 10) / log10(top * 10)).toFloat()
    val from by animateFloatAsState(at(lowHz), glide, label = "from")
    val to by animateFloatAsState(at(highHz), glide, label = "to")
    val color by animateColorAsState(if (highHz > maxHz || lowHz >= highHz) colors.error else colors.primary, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "band")
    val measurer = rememberTextMeasurer()
    val labels = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp)
    Canvas(modifier.fillMaxWidth().height(34.dp).clearAndSetSemantics { }) {
        val bar = 12.dp.toPx()
        val round = CornerRadius(bar / 2)
        drawRoundRect(colors.surfaceContainerHighest, size = Size(size.width, bar), cornerRadius = round)
        val x = from.coerceIn(0f, 1f) * size.width
        val width = max(bar, to.coerceIn(0f, 1f) * size.width - x)
        drawRoundRect(color, Offset(x.coerceAtMost(size.width - width), 0f), Size(width, bar), round)
        val marks = listOf(0.1, 1.0, 10.0, 100.0).filter { it < top * 0.7 } + top
        for (hz in marks) {
            val label = measurer.measure(AnalysisSettings.fmt(Math.round(hz * 10) / 10.0), labels)
            drawText(label, topLeft = Offset((at(hz) * size.width - label.size.width / 2).coerceIn(0f, size.width - label.size.width), bar + 4.dp.toPx()))
        }
    }
}
