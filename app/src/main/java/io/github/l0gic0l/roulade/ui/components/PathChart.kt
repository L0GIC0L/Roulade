package io.github.l0gic0l.roulade.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.l0gic0l.roulade.analysis.AnalysisSettings.Companion.fmt
import io.github.l0gic0l.roulade.dsp.PointMotion
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A round number of at least [v]: 1, 2 or 5 and its tenfolds. */
internal fun roundUp(v: Double): Double {
    if (v <= 0) return 1.0
    val ten = 10.0.pow(floor(log10(v)))
    return listOf(1.0, 2.0, 5.0, 10.0).first { it * ten >= v * 0.9999 } * ten
}

/** The two colors of a [PathChart]: to the side, and up and down. */
@Composable
fun sidewaysColor(): Color = MaterialTheme.colorScheme.tertiary

@Composable
fun uprightColor(): Color = MaterialTheme.colorScheme.primary

/** Where a point was over time, to the side and up and down, each times [scale] in [unit]. */
@Composable
fun PathChart(motion: PointMotion, scale: Double, unit: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp)
    val sideways = sidewaysColor()
    val upright = uprightColor()
    val farthest = maxOf(motion.sideways.maxOf { abs(it) }, motion.upright.maxOf { abs(it) }) * scale
    val top = roundUp(farthest)
    Canvas(modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = "Movement over ${fmt(Math.round(motion.seconds * 10) / 10.0)} seconds" }) {
        val bottom = size.height - 18.dp.toPx()
        val head = 6.dp.toPx()
        val middle = (head + bottom) / 2
        fun y(v: Double) = (middle - v / top * (bottom - head) / 2).toFloat()
        for (v in listOf(-top, 0.0, top)) drawLine(colors.outlineVariant, Offset(0f, y(v)), Offset(size.width, y(v)), if (v == 0.0) 2f else 1f)
        val n = motion.sideways.size
        // More frames than the chart is wide would only cost time: per pixel, the lowest and the highest.
        fun way(s: FloatArray) = Path().apply {
            val columns = size.width.toInt().coerceAtLeast(1)
            if (n <= columns * 2) s.forEachIndexed { i, v ->
                val x = i * size.width / (n - 1)
                if (i == 0) moveTo(x, y(v * scale)) else lineTo(x, y(v * scale))
            } else for (c in 0 until columns) {
                val part = s.copyOfRange((c.toLong() * n / columns).toInt(), ((c + 1).toLong() * n / columns).toInt())
                if (c == 0) moveTo(0f, y(part.first() * scale))
                lineTo(c.toFloat(), y(part.min() * scale)); lineTo(c.toFloat(), y(part.max() * scale))
            }
        }
        val stroke = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(way(motion.sideways), sideways, style = stroke)
        drawPath(way(motion.upright), upright, style = stroke)
        drawText(measurer.measure("${fmt(top)} $unit", style), topLeft = Offset(0f, head))
        for (k in 0..4) {
            val label = measurer.measure("${fmt(Math.round(motion.seconds * k / 4 * 10) / 10.0)} s", style)
            drawText(label, topLeft = Offset((size.width * k / 4 - label.size.width / 2).coerceIn(0f, size.width - label.size.width), bottom + 2.dp.toPx()))
        }
    }
}
