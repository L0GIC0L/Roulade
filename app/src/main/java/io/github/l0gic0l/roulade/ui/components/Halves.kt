package io.github.l0gic0l.roulade.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.l0gic0l.roulade.ui.adaptive.HingeSplit
import io.github.l0gic0l.roulade.ui.adaptive.currentFold

/**
 * A scrolling list below a bar as high as [padding] says, with [room] to spare at its end. On a foldable half open
 * [first] and [second] lie on either side of the hinge, each scrolling by itself, so that no card runs across it. Unfolded flat there is room for both beside each other as well.
 */
@Composable
fun Halves(padding: PaddingValues, room: Dp, gap: Dp, first: LazyListScope.() -> Unit, second: LazyListScope.() -> Unit) {
    val fold = currentFold()
    val end = padding.calculateBottomPadding() + room
    @Composable
    fun list(modifier: Modifier, content: LazyListScope.() -> Unit) = LazyColumn(
        modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = end), verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
    val below = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
    BoxWithConstraints(below) {
        when {
            fold.halfOpen -> HingeSplit(fold.book, fold.hinge, first = { list(it, first) }, second = { list(it, second) })
            maxWidth >= TwoColumns -> HingeSplit(true, null, first = { list(it, first) }, second = { list(it, second) })
            else -> list(Modifier) { first(); second() }
        }
    }
}

/** From this width on, as on an unfolded Pixel Fold, a screen shows its two halves side by side. */
val TwoColumns = 600.dp
