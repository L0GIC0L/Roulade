package io.github.l0gic0l.roulade.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.VideoStable
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.ui.AppViewModel
import io.github.l0gic0l.roulade.ui.Recording
import io.github.l0gic0l.roulade.ui.Screen
import io.github.l0gic0l.roulade.ui.components.Halves
import io.github.l0gic0l.roulade.ui.expressive.Badge
import io.github.l0gic0l.roulade.ui.expressive.SectionTitle
import io.github.l0gic0l.roulade.ui.expressive.ShapeBadge
import io.github.l0gic0l.roulade.ui.expressive.Stack
import io.github.l0gic0l.roulade.ui.expressive.arriving
import io.github.l0gic0l.roulade.ui.expressive.pressedStackShape
import java.text.DateFormat

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.open(uri, null, "Gallery video")
    }
    var toDelete by remember { mutableStateOf<Recording?>(null) }
    var resultToDelete by remember { mutableStateOf<Outcome?>(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text("Roulade", fontWeight = FontWeight.Bold) },
                subtitle = { Text("Motion amplification for structures") },
                actions = { IconButton(onClick = { vm.screen = Screen.Settings }) { Icon(Icons.Outlined.Settings, "Settings") } },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Halves(
            padding, room = 24.dp, gap = 2.dp,
            first = {
                item {
                    ActionCard(
                        index = 0,
                        icon = Icons.Outlined.Videocam,
                        title = "Record with sensors",
                        text = "Video plus gyroscope, accelerometer and gravity, so shake can be removed. Includes a spirit level.",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { vm.screen = Screen.Capture },
                    )
                }
                item {
                    ActionCard(
                        index = 1,
                        icon = Icons.Outlined.VideoLibrary,
                        title = "Open a video",
                        text = "Any clip from your gallery, including slow motion from the camera app (no sensor stabilisation).",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    )
                }
                if (vm.loading) item { LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp)) }
            },
            second = {
                item {
                    SectionTitle("Recordings", Modifier.padding(top = 16.dp, bottom = 8.dp))
                }
                if (vm.recordings.isEmpty()) {
                    item {
                        Text(
                            "Clips you record in Roulade appear here with their sensor logs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                        )
                    }
                }
                itemsIndexed(vm.recordings, key = { _, r -> r.video.path }) { i, r ->
                    RecordingRow(
                        r, i, vm.recordings.size, Modifier.animateItem().arriving(i + 2),
                        onOpen = { vm.openRecording(r) },
                        onShare = { context.startActivity(vm.shareRecordingIntent(r)) },
                        onDelete = { toDelete = r },
                    )
                }
                if (vm.results.isNotEmpty()) item(key = "results") { SectionTitle("Results", Modifier.padding(top = 16.dp, bottom = 8.dp)) }
                itemsIndexed(vm.results, key = { _, o -> o.video.path }) { i, o ->
                    ResultRow(
                        o, i, vm.results.size, Modifier.animateItem().arriving(vm.recordings.size + i + 2),
                        onOpen = { vm.openResult(o) },
                        onShare = { context.startActivity(vm.shareResultIntent(o)) },
                        onDelete = { resultToDelete = o },
                    )
                }
                item { FieldTips(vm.recordings.size + vm.results.size + 2) }
            },
        )
    }

    resultToDelete?.let { o ->
        AlertDialog(
            onDismissRequest = { resultToDelete = null },
            icon = { Icon(Icons.Outlined.Delete, null) },
            title = { Text("Delete result?") },
            text = { Text("The amplified video will be removed from Roulade. A copy you saved to the gallery stays.") },
            confirmButton = { TextButton(onClick = { vm.deleteResult(o); resultToDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { resultToDelete = null }) { Text("Cancel") } },
        )
    }

    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            icon = { Icon(Icons.Outlined.Delete, null) },
            title = { Text("Delete recording?") },
            text = { Text("The video and its sensor log will be removed from Roulade.") },
            confirmButton = { TextButton(onClick = { vm.deleteRecording(r); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

/** A recording in the stack. Its badge changes shape while it is pressed. */
@Composable
private fun RecordingRow(r: Recording, index: Int, count: Int, modifier: Modifier, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(onClick = onOpen, interactionSource = interaction, shape = pressedStackShape(index, count, pressed), color = scheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(Icons.Outlined.Movie, Badge.COOKIE, scheme.primaryContainer, scheme.onPrimaryContainer, active = pressed)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(r.date), style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("%.1f MB".format(r.sizeMb), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    if (r.sensors != null) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Outlined.Sensors, null, Modifier.size(16.dp), tint = scheme.primary)
                        Text(" sensor log", style = MaterialTheme.typography.bodyMedium, color = scheme.primary)
                    }
                }
            }
            IconButton(onClick = onShare) { Icon(Icons.Outlined.Share, "Share video and sensor CSV") }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete") }
        }
    }
}

/** A finished video in the stack below the recordings, with what tells it from the others: how much, and in which band. */
@Composable
private fun ResultRow(o: Outcome, index: Int, count: Int, modifier: Modifier, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(onClick = onOpen, interactionSource = interaction, shape = pressedStackShape(index, count, pressed), color = scheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(Icons.Outlined.Insights, Badge.PUFFY, scheme.tertiaryContainer, scheme.onTertiaryContainer, active = pressed)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(o.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    o.numbers.take(2).joinToString(" · ") { it.second }, style = MaterialTheme.typography.bodyMedium, color = scheme.tertiary,
                )
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(o.date) + " · %.1f MB".format(o.sizeMb),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onShare) { Icon(Icons.Outlined.Share, "Share result") }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete result") }
        }
    }
}

/** One of the two ways to start, stacked on each other. */
@Composable
private fun ActionCard(index: Int, icon: ImageVector, title: String, text: String, container: Color, content: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        onClick = onClick, interactionSource = interaction, shape = pressedStackShape(index, 2, pressed), color = container, contentColor = content,
        modifier = Modifier.fillMaxWidth().arriving(index),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(icon, Badge.PUFFY, content, container, size = 60.dp, active = pressed)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val Tips = listOf(
    Icons.Outlined.VideoStable to "Use a tripod or brace the phone. Sensor stabilisation removes what's left.",
    Icons.Outlined.LightMode to "Lock exposure in steady, bright light; flicker and noise get amplified.",
    Icons.Outlined.Speed to "Capture more than twice the frequency you want to see: 30 fps shows up to 15 Hz.",
    Icons.Outlined.Insights to "Not sure of the frequency? Use the frequency finder on the analysis screen.",
    Icons.Outlined.Straighten to "Compare with known references; amplified motion is a visual aid, not a measurement.",
)

@Composable
private fun FieldTips(first: Int) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        SectionTitle("Field tips", Modifier.padding(bottom = 8.dp))
        Stack(Tips.withIndex().toList()) { (i, tip), shape ->
            Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().arriving(first + i)) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(tip.first, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(16.dp))
                    Text(tip.second, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
