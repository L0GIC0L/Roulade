package io.github.l0gic0l.roulade.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.analysis.AnalysisSettings.Companion.fmt
import io.github.l0gic0l.roulade.dsp.PointMotion
import io.github.l0gic0l.roulade.dsp.PointTracker
import io.github.l0gic0l.roulade.ui.AppViewModel
import io.github.l0gic0l.roulade.ui.components.Hint
import io.github.l0gic0l.roulade.ui.components.NumberField
import io.github.l0gic0l.roulade.ui.components.PathChart
import io.github.l0gic0l.roulade.ui.components.SettingsSection
import io.github.l0gic0l.roulade.ui.components.SpectrumChart
import io.github.l0gic0l.roulade.ui.components.sidewaysColor
import io.github.l0gic0l.roulade.ui.components.uprightColor
import io.github.l0gic0l.roulade.ui.theme.corner
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10

/** Measures how one place in the picture moves. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PointSection(vm: AppViewModel, s: AnalysisSettings) {
    SettingsSection("One point", Icons.Outlined.GpsFixed, "Measure how a single place moves") {
        Hint(
            when {
                vm.marking && vm.known.isEmpty() -> "Touch one end of something you know the length of."
                vm.marking -> "Now touch its other end."
                vm.point == null -> "Touch the place to measure. A corner or a spot with contrast works best; an edge shows only movement across it."
                else -> "What is in the square is followed. Touch somewhere else to move it."
            },
        )
        PointPicture(vm)
        val progress = vm.pointProgress
        if (progress != null) LinearWavyProgressIndicator(progress = { vm.pointProgress ?: 0f }, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (progress == null) FilledTonalButton(onClick = vm::measurePoint, enabled = vm.point != null && !vm.marking) {
                Icon(Icons.Outlined.GpsFixed, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(if (vm.pointMotion == null) "Measure this point" else "Measure again")
            }
            if (vm.marking || vm.known.isNotEmpty()) TextButton(onClick = { vm.markLength(false) }) { Text("Remove the length") }
            else TextButton(onClick = { vm.markLength(true) }) {
                Icon(Icons.Outlined.Straighten, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Mark a known length")
            }
        }
        if (vm.known.size == 2) {
            NumberField("Its length", vm.knownMm, { vm.knownMm = it }, Modifier.fillMaxWidth(), suffix = "mm")
            Hint(
                vm.mmPerPixel?.let { "One pixel is ${digits(it)} mm. This holds only for what is as far from the camera as the marked length, and is as exact as the marks." }
                    ?: "With its length, results are also given in millimetres.",
            )
        }
        vm.pointMotion?.let { PointResult(vm, s, it) }
    }
}

/** The first frame, with the marks on it. */
@Composable
private fun PointPicture(vm: AppViewModel) {
    val picture = vm.thumbnail ?: return
    val info = vm.clip?.info ?: return
    val (w, h) = if (info.rotation % 180 == 0) info.width to info.height else info.height to info.width
    val mark = MaterialTheme.colorScheme.primary
    val length = MaterialTheme.colorScheme.tertiary
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.heightIn(max = 420.dp).aspectRatio(w.toFloat() / h, matchHeightConstraintsFirst = h > w).clip(corner(16.dp))
                .pointerInput(vm) { detectTapGestures { p -> vm.touchPicture(Offset((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))) } },
        ) {
            Image(picture.asImageBitmap(), "Picture to choose a point in", Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize()) {
                fun at(o: Offset) = Offset(o.x * size.width, o.y * size.height)
                val thin = 2.dp.toPx()
                vm.known.forEach { drawCircle(Color.White, 6.dp.toPx(), at(it)); drawCircle(length, 4.dp.toPx(), at(it)) }
                if (vm.known.size == 2) {
                    drawLine(Color.White, at(vm.known[0]), at(vm.known[1]), thin * 2, StrokeCap.Round)
                    drawLine(length, at(vm.known[0]), at(vm.known[1]), thin, StrokeCap.Round)
                }
                vm.point?.let { p ->
                    // As large as what is followed, and moved into the picture as the tracker does it.
                    val side = PointTracker.sizeFor(w, h) * size.width / w
                    val c = Offset(at(p).x.coerceIn(side / 2, size.width - side / 2), at(p).y.coerceIn(side / 2, size.height - side / 2))
                    val corner = Offset(c.x - side / 2, c.y - side / 2)
                    drawRoundRect(Color.White, corner, Size(side, side), CornerRadius(4.dp.toPx()), Stroke(thin * 2))
                    drawRoundRect(mark, corner, Size(side, side), CornerRadius(4.dp.toPx()), Stroke(thin))
                    drawCircle(Color.White, 3.dp.toPx(), c); drawCircle(mark, 2.dp.toPx(), c)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointResult(vm: AppViewModel, s: AnalysisSettings, m: PointMotion) {
    val mm = vm.mmPerPixel
    val scale = mm ?: 1.0
    val unit = if (mm != null) "mm" else "px"
    PathChart(m, scale, unit)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Legend(sidewaysColor(), "Sideways")
        Legend(uprightColor(), "Up and down")
    }
    Text(
        "Moves ${digits(m.range * scale)} $unit from end to end" + if (mm != null) " (${digits(m.range.toDouble())} px)" else "",
        style = MaterialTheme.typography.titleMedium,
    )
    SpectrumChart(m.spectrum, s.lowHz, s.highHz, vm.clipFps / 2, onTapFrequency = { vm.centreBandOn(it) })
    if (m.swings.isEmpty()) Hint("No vibration stands out from the noise here.")
    else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        m.swings.forEach { w ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AssistChip(onClick = { vm.centreBandOn(w.hz.toDouble()) }, label = { Text("${fmt(Math.round(w.hz * 100) / 100.0)} Hz") })
                Column {
                    Text("±${withError(w.size * scale, w.uncertainty * scale)} $unit", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "sideways ${likeError(w.sideways * scale, w.uncertainty * scale)}, up and down ${likeError(w.upright * scale, w.uncertainty * scale)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    Hint(
        buildString {
            append("A swing of ±1 goes one to each side. The number in brackets is how far off noise may put it; haze and a camera that moves can add to that.")
            if (m.swings.any { it.size < 1 }) append(" Video compression swallows part of a movement of less than a pixel, so the real one may well be larger. Film from closer or in higher quality to be surer.")
            if (m.edgeOnly) append(" This place shows only an edge, so movement along it is not seen.")
            if (m.lost > 0) append(" The point was not found in ${m.lost} of ${m.sideways.size} frames, which keep the last position.")
        },
    )
    val context = LocalContext.current
    AssistChip(
        onClick = { vm.sharePointIntent()?.let(context::startActivity) }, label = { Text("Share movement as CSV") },
        leadingIcon = { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)) },
    )
}

@Composable
private fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
    Text(text, style = MaterialTheme.typography.labelMedium)
}

/** Two digits that count, and never more than four behind the point. */
internal fun digits(v: Double): String = places(v, (1 - floor(log10(v.coerceAtLeast(1e-9))).toInt()).coerceIn(0, 4))

/** A number with as many digits as its error leaves standing, and the error in brackets, such as "0.42 (0.03)". */
internal fun withError(v: Double, error: Double): String {
    val n = placesOf(error)
    return "${places(v, n)} (${places(error, n)})"
}

/** A number with as many digits as an [error] leaves standing. */
private fun likeError(v: Double, error: Double) = places(v, placesOf(error))

private fun placesOf(error: Double) = (-floor(log10(error.coerceAtLeast(1e-4))).toInt()).coerceIn(0, 4)

private fun places(v: Double, n: Int) = String.format(Locale.US, "%.${n}f", v)
