package io.github.l0gic0l.roulade.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.l0gic0l.roulade.video.Comparison

/** The clip on the left of a line and the result on the right, frame by frame in step. The line follows the finger, a tap stops the picture. */
@Composable
fun CompareView(c: Comparison, modifier: Modifier = Modifier) {
    val images = remember(c) { c.frames.map { (a, b) -> a.asImageBitmap() to b.asImageBitmap() } }
    var line by rememberSaveable { mutableFloatStateOf(0.5f) }
    var frame by remember(c) { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(c, playing) {
        if (!playing || images.size < 2) return@LaunchedEffect
        val first = frame
        val start = withFrameNanos { it }
        while (true) withFrameNanos { frame = ((first + (it - start) / 1e6 / c.stepMs).toLong() % images.size).toInt() }
    }
    Box(
        modifier
            .semantics {
                contentDescription = "Original on the left of the line, result on the right"
                progressBarRangeInfo = ProgressBarRangeInfo(line, 0f..1f)
                setProgress { line = it.coerceIn(0f, 1f); true }
            }
            .pointerInput(Unit) { detectTapGestures { playing = !playing } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragStart = { line = (it.x / size.width).coerceIn(0f, 1f) }) { change, _ ->
                    change.consume()
                    line = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val (before, after) = images[frame]
            val whole = IntSize(size.width.toInt(), size.height.toInt())
            val x = size.width * line
            clipRect(right = x) { drawImage(before, dstSize = whole) }
            clipRect(left = x) { drawImage(after, dstSize = whole) }
            drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), 5.dp.toPx())
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            drawCircle(Color.Black.copy(alpha = 0.35f), 13.dp.toPx(), Offset(x, size.height / 2))
            drawCircle(Color.White, 11.dp.toPx(), Offset(x, size.height / 2))
        }
        if (line > 0.25f) Tag("Original", Modifier.align(Alignment.TopStart))
        if (line < 0.75f) Tag("Result", Modifier.align(Alignment.TopEnd))
        if (!playing) Icon(Icons.Outlined.PlayArrow, "Stopped", Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(6.dp), tint = Color.White)
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier) = Text(
    text, modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    color = Color.White, style = MaterialTheme.typography.labelMedium,
)
