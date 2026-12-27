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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.ui.AppViewModel
import io.github.l0gic0l.roulade.ui.Screen
import io.github.l0gic0l.roulade.ui.adaptive.HingeSplit
import io.github.l0gic0l.roulade.ui.adaptive.currentFold
import io.github.l0gic0l.roulade.ui.components.ChoiceRow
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
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProcessingScreen(vm: AppViewModel) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { /* Use Cancel. */ }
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
                    "About ${eta / 60}:${"%02d".format(eta % 60)} left",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Keep Roulade open; the screen stays on until it finishes.",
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
    val clip = vm.clip ?: return
    val report = vm.report
    val context = LocalContext.current
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    BackHandler { vm.screen = Screen.Analyze }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Result", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { vm.screen = Screen.Analyze }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val watch = @Composable {
            ChoiceRow(
                label = null,
                options = listOf(false, true),
                selected = showOriginal,
                labelOf = { if (it) "Original" else "Result" },
                onSelect = { showOriginal = it },
            )
            val aspect = if (showOriginal || report == null) {
                clip.info.displayAspect
            } else if (clip.info.rotation % 180 == 0) {
                report.width.toFloat() / report.height
            } else {
                report.height.toFloat() / report.width
            }
            Card(
                shape = corner(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val uri = if (showOriginal) clip.uri else Uri.fromFile(vm.resultFile)
                    LoopingVideo(uri, "${vm.resultVersion}", Modifier.aspectRatio(aspect))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = vm::saveResult, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.Outlined.SaveAlt, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Save")
                }
                FilledTonalButton(
                    onClick = { context.startActivity(vm.shareResultIntent()) },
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
            report?.let { RunSummary(it, vm.settings, vm.clipFps) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { vm.screen = Screen.Analyze }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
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

/** What was done to the clip: the numbers that matter in a block of cards, the rest below them. */
@Composable
private fun RunSummary(r: AmplifyReport, s: AnalysisSettings, fps: Double) {
    val scheme = MaterialTheme.colorScheme
    val numbers = listOf(
        "Amplification" to "${s.alpha.roundToInt()}×",
        "Band" to "${AnalysisSettings.fmt(s.lowHz)}–${AnalysisSettings.fmt(s.highHz)} Hz",
        "Output" to "${r.width}×${r.height}",
        "Speed" to speedLabel(s.playbackSpeed).replaceFirstChar(Char::uppercase),
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionTitle("Run summary", Modifier.padding(bottom = 6.dp))
        numbers.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pair.forEachIndexed { column, (label, value) ->
                    Surface(
                        shape = blockShape(row, 3, column, 2), color = scheme.surfaceContainer,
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
                val style = MaterialTheme.typography.bodyMedium
                Text("${s.viewMode.label}, ${r.frames} frames", style = style)
                Text("Filter of order ${s.filterOrder} at ${AnalysisSettings.fmt(fps)} fps", style = style)
                if (r.stabilized) {
                    r.sync?.let { sync ->
                        Text(
                            if (sync.automatic) {
                                "Sensors auto-synced: offset ${sync.offsetMs.roundToInt()} ms, match ${"%.2f".format(sync.score)}" +
                                    if (sync.extraRotationDeg != 0) ", axes turned ${sync.extraRotationDeg}°" else ""
                            } else {
                                "Sensors aligned with the manual offset (${sync.offsetMs.roundToInt()} ms)"
                            },
                            style = style,
                        )
                    }
                    Text("Average stabilisation correction ${"%.1f".format(r.correctionRmsPx)} px", style = style)
                } else {
                    Text("Not stabilised", style = style)
                }
                r.notes.forEach { Text(it, color = scheme.tertiary, style = style) }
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
private fun LoopingVideo(uri: Uri, version: String, modifier: Modifier) {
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
            val tag = "$uri#$version"
            if (view.tag != tag) {
                view.tag = tag
                view.setVideoURI(uri)
            }
        },
        onRelease = { it.stopPlayback() },
        modifier = modifier,
    )
}
