package io.github.l0gic0l.roulade.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VideoStable
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.l0gic0l.roulade.ui.adaptive.Fold
import io.github.l0gic0l.roulade.ui.adaptive.rememberFold
import io.github.l0gic0l.roulade.ui.motion.decorativeMotion
import io.github.l0gic0l.roulade.ui.screens.AnalyzeScreen
import io.github.l0gic0l.roulade.ui.screens.CaptureScreen
import io.github.l0gic0l.roulade.ui.screens.HomeScreen
import io.github.l0gic0l.roulade.ui.screens.ProcessingScreen
import io.github.l0gic0l.roulade.ui.screens.ResultScreen
import io.github.l0gic0l.roulade.ui.settings.SettingPage
import io.github.l0gic0l.roulade.ui.settings.SettingsScreen
import io.github.l0gic0l.roulade.ui.settings.settingGroup
import io.github.l0gic0l.roulade.ui.theme.AppLook

/** The whole app in the look chosen in Settings. */
@Composable
fun RouladeApp(vm: AppViewModel = viewModel(), fold: Fold = rememberFold()) = AppLook(vm.look, fold) { Screens(vm) }

@Composable
private fun Screens(vm: AppViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.error) { vm.error?.let { snackbar.showSnackbar(it); vm.error = null } }
    LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }
    LaunchedEffect(Unit) { vm.refreshRecordings(); vm.refreshResults() }

    /** The page of Settings that is open, if any. */
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val moving = decorativeMotion()
    // The home screen keeps its place while another one is open.
    val places = rememberSaveableStateHolder()
    AnimatedContent(targetState = vm.screen, transitionSpec = {
        // The camera and the videos are on surfaces of their own, which would not follow a movement: those screens only fade.
        val still = !moving || listOf(initialState, targetState).any { it == Screen.Capture || it == Screen.Result }
        when {
            still -> fadeIn(fade) togetherWith fadeOut(fade)
            targetState == Screen.Home -> (fadeIn(fade) + scaleIn(spatial, 1.06f)) togetherWith (fadeOut(fade) + scaleOut(spatial, 0.9f))
            else -> (fadeIn(fade) + scaleIn(spatial, 0.9f)) togetherWith (fadeOut(fade) + scaleOut(spatial, 1.06f))
        }
    }, label = "screen") { screen ->
        when (screen) {
            Screen.Home -> places.SaveableStateProvider("home") { HomeScreen(vm, snackbar) }
            Screen.Capture -> CaptureScreen(vm, snackbar)
            Screen.Analyze -> AnalyzeScreen(vm, snackbar)
            Screen.Processing -> ProcessingScreen(vm)
            Screen.Result -> ResultScreen(vm, snackbar)
            Screen.Settings -> {
                BackHandler { vm.screen = Screen.Home }
                SettingsScreen(
                    prefs = vm.look,
                    change = vm::changeLook,
                    open = settingsPage,
                    onOpen = { settingsPage = it },
                    onAbout = { showAbout = true },
                    more = listOf(recordingPage(vm)),
                    onBack = { vm.screen = Screen.Home },
                )
            }
        }
    }
    if (showAbout) AboutDialog { showAbout = false }
}

/** How new recordings are made; the recording screen has the same choices, and only the rates this phone can do. */
private fun recordingPage(vm: AppViewModel): SettingPage {
    val c = vm.captureConfig
    val rates = listOf(30, 60)
    val qualities = listOf("HD", "FHD", "UHD")
    return SettingPage(
        "recording", "Recording", "Frame rate, resolution and what stays locked", Icons.Rounded.Videocam, 158f,
        groups = listOf(
            settingGroup("Video") {
                pick("Frame rate", "Shows motion up to half of it. Where a phone cannot do 60, it records at 30.", Icons.Rounded.Speed, rates.map { "$it fps" }, rates.indexOf(c.fps)) { vm.updateCapture(c.copy(fps = rates[it])) }
                pick("Resolution", null, Icons.Rounded.HighQuality, listOf("720p", "1080p", "4K"), qualities.indexOf(c.quality)) { vm.updateCapture(c.copy(quality = qualities[it])) }
                toggle("Lock exposure", "Flicker and changing light would be amplified too", Icons.Rounded.Exposure, c.lockExposure) { vm.updateCapture(c.copy(lockExposure = it)) }
            },
            settingGroup("Sensors") {
                toggle("Phone OIS/EIS off", "Lets Roulade's own sensor stabilisation work properly", Icons.Rounded.VideoStable, c.disablePhoneStabilization) { vm.updateCapture(c.copy(disablePhoneStabilization = it)) }
                toggle("Max sensor rate", "Logs the gyroscope and accelerometer as fast as the phone can", Icons.Rounded.Sensors, c.fastestSensors) { vm.updateCapture(c.copy(fastestSensors = it)) }
            },
        ),
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val links = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("About Roulade") },
        text = { Text("Makes small movements of structures visible by enlarging only the motion inside a frequency band. Results are a visual aid, not calibrated measurements.") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = { runCatching { links.openUri("https://github.com/L0GIC0L/Roulade") } }) { Text("Source code") } },
    )
}
