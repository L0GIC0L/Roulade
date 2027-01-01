package io.github.l0gic0l.roulade.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.ui.AppViewModel
import io.github.l0gic0l.roulade.ui.Screen
import io.github.l0gic0l.roulade.ui.adaptive.HingeSplit
import io.github.l0gic0l.roulade.ui.adaptive.currentFold
import io.github.l0gic0l.roulade.ui.components.ChoiceRow
import io.github.l0gic0l.roulade.ui.components.CompareView
import io.github.l0gic0l.roulade.ui.components.TwoColumns
import io.github.l0gic0l.roulade.ui.expressive.Fitting
import io.github.l0gic0l.roulade.ui.expressive.RollingText
import io.github.l0gic0l.roulade.ui.expressive.SectionTitle
import io.github.l0gic0l.roulade.ui.expressive.arriving
import io.github.l0gic0l.roulade.ui.expressive.blockShape
import io.github.l0gic0l.roulade.ui.expressive.stackShape
import io.github.l0gic0l.roulade.ui.motion.decorativeMotion
import io.github.l0gic0l.roulade.ui.theme.corner
import io.github.l0gic0l.roulade.video.AmplifyReport
import io.github.l0gic0l.roulade.video.Comparison
import io.github.l0gic0l.roulade.work.timeLeft
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProcessingScreen(vm: AppViewModel) {
    val moving = decorativeMotion()
    Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("Processing", fontWeight = FontWeight.Bold) }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                val stroke = Stroke(with(LocalDensity.current) { 12.dp.toPx() }, cap = StrokeCap.Round)
                CircularWavyProgressIndicator(
                    progress = { vm.progress },
                    modifier = Modifier.size(200.dp),
                    stroke = stroke,
                    trackStroke = stroke,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    amplitude = { if (moving && it in 0.05f..0.95f) 1f else 0f },
                    wavelength = 36.dp,
                )
                RollingText("${(vm.progress * 100).roundToInt()}%", style = MaterialTheme.typography.displaySmall)
            }
            Spacer(Modifier.height(28.dp))
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(vm.stage, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "stage") { Text(it, style = MaterialTheme.typography.titleLarge) }
            vm.etaSeconds?.let { eta ->
                Text(
                    timeLeft(eta),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "You can leave the app or turn the screen off. It goes on, and a notice shows how far it is.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = vm::cancel) {
                Icon(Icons.Outlined.Close, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Cancel")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ResultScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val outcome = vm.result ?: return
    val fresh = vm.fresh
    // Of an older one the clip may be gone. What came from the gallery can no longer be read once the app was closed.
    val source = remember(outcome) { Uri.parse(outcome.source).takeIf { fresh || it.scheme == "file" && it.path?.let(::File)?.exists() == true } }
    val leave = { vm.screen = if (fresh) Screen.Analyze else Screen.Home }
    val context = LocalContext.current
    var view by rememberSaveable { mutableStateOf(View.RESULT) }
    // Where the piece that is compared begins, as part of the result.
    var piece by rememberSaveable { mutableFloatStateOf(0f) }
    BackHandler(onBack = leave)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Result", fontWeight = FontWeight.Bold)
                        if (!fresh) Text(outcome.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, if (fresh) "Back to settings" else "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val watch = @Composable {
            if (source != null) ChoiceRow(
                label = null,
                options = View.entries.filter { it != View.COMPARE || outcome.pairing != null },
                selected = view,
                labelOf = { it.label },
                onSelect = { view = it },
            )
            val original = source.takeIf { view == View.ORIGINAL }
            val aspect = if (original != null) outcome.sourceAspect else outcome.aspect
            Card(
                shape = corner(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (view == View.COMPARE) Compared(vm, outcome, piece, Modifier.aspectRatio(aspect))
                    else LoopingVideo(original ?: Uri.fromFile(outcome.video), Modifier.aspectRatio(aspect))
                }
            }
            if (view == View.COMPARE) {
                var at by remember { mutableFloatStateOf(piece) }
                Slider(at, { at = it }, onValueChangeFinished = { piece = at }, modifier = Modifier.semantics { contentDescription = "Which part of the video is compared" })
                Text("A few seconds, over and over. Drag the line across the picture, and tap it to stop. The slider picks another part of the video.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = vm::saveResult, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.Outlined.SaveAlt, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Save")
                }
                FilledTonalButton(
                    onClick = { context.startActivity(vm.shareResultIntent(outcome)) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Share")
                }
            }
        }
        val about = @Composable {
            RunSummary(outcome)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (fresh) OutlinedButton(onClick = { vm.screen = Screen.Analyze }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Adjust")
                }
                OutlinedButton(onClick = { vm.screen = Screen.Home }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Home, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Home")
                }
            }
        }

        @Composable
        fun page(modifier: Modifier, content: @Composable () -> Unit) = Column(
            modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }

        val fold = currentFold()
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            when {
                fold.halfOpen -> HingeSplit(fold.book, fold.hinge, first = { page(it, watch) }, second = { page(it, about) })
                maxWidth >= TwoColumns -> HingeSplit(true, null, first = { page(it, watch) }, second = { page(it, about) })
                else -> page(Modifier.fillMaxSize()) { watch(); about() }
            }
        }
    }
}

private enum class View(val label: String) { RESULT("Result"), ORIGINAL("Original"), COMPARE("Compare") }

/** Both videos in one picture, once their frames are read. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Compared(vm: AppViewModel, o: Outcome, at: Float, modifier: Modifier) {
    val read by produceState<Result<Comparison>?>(null, o, at) {
        value = null
        value = try { Result.success(vm.compare(o, at)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
    }
    val now = read
    val ready = now?.getOrNull()
    if (ready != null) CompareView(ready, modifier)
    else Box(modifier, contentAlignment = Alignment.Center) {
        if (now == null) LoadingIndicator() else Text("These two cannot be compared. The clip may have been changed or moved.", Modifier.padding(24.dp), textAlign = TextAlign.Center)
    }
}

/** The numbers that matter about a run. */
internal fun numbersOf(r: AmplifyReport, s: AnalysisSettings) = listOf(
    "Amplification" to "${s.alpha.roundToInt()}×",
    "Band" to "${AnalysisSettings.fmt(s.lowHz)}–${AnalysisSettings.fmt(s.highHz)} Hz",
    "Output" to "${r.width}×${r.height}",
    "Speed" to speedLabel(s.playbackSpeed).replaceFirstChar(Char::uppercase),
)

/** The rest of it, in lines. */
internal fun factsOf(r: AmplifyReport, s: AnalysisSettings, fps: Double): List<String> = buildList {
    add("${s.viewMode.label}, ${r.frames} frames")
    add("Filter of order ${s.filterOrder} at ${AnalysisSettings.fmt(fps)} fps")
    if (!r.stabilized) { add("Not stabilised"); return@buildList }
    r.sync?.let { sync ->
        add(
            if (sync.automatic) {
                "Sensors auto-synced: offset ${sync.offsetMs.roundToInt()} ms, match ${"%.2f".format(sync.score)}" +
                    if (sync.extraRotationDeg != 0) ", axes turned ${sync.extraRotationDeg}°" else ""
            } else {
                "Sensors aligned with the manual offset (${sync.offsetMs.roundToInt()} ms)"
            },
        )
    }
    add("Average stabilisation correction ${"%.1f".format(r.correctionRmsPx)} px")
}

/** What was done to the clip: the numbers that matter in a block of cards, the rest below them. */
@Composable
private fun RunSummary(o: Outcome) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionTitle("Run summary", Modifier.padding(bottom = 6.dp))
        val rows = o.numbers.chunked(2)
        rows.forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pair.forEachIndexed { column, (label, value) ->
                    Surface(
                        shape = blockShape(row, rows.size + 1, column, 2), color = scheme.surfaceContainer,
                        modifier = Modifier.weight(1f).arriving(row * 2 + column),
                    ) {
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            Fitting(value, style = MaterialTheme.typography.titleLarge.copy(color = scheme.primary, fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
        Surface(shape = stackShape(1, 2), color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth().arriving(4)) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                o.facts.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                o.notes.forEach { Text(it, color = scheme.tertiary, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

internal fun speedLabel(speed: Float) = when {
    speed >= 0.99f -> "real-time"
    else -> "1/${(1 / speed).roundToInt()}"
}

/** Silent, looping playback using the platform VideoView. */
@Composable
private fun LoopingVideo(uri: Uri, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            VideoView(ctx).apply {
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    start()
                }
            }
        },
        update = { view ->
            if (view.tag != uri) {
                view.tag = uri
                view.setVideoURI(uri)
            }
        },
        onRelease = { it.stopPlayback() },
        modifier = modifier,
    )
}
