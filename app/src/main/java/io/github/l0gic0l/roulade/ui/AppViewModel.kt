package io.github.l0gic0l.roulade.ui

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.analysis.BandPreset
import io.github.l0gic0l.roulade.capture.CaptureConfig
import io.github.l0gic0l.roulade.data.LookStore
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.data.OutcomeStore
import io.github.l0gic0l.roulade.data.UiPrefs
import io.github.l0gic0l.roulade.dsp.PointMotion
import io.github.l0gic0l.roulade.dsp.Spectrum
import io.github.l0gic0l.roulade.stab.SensorLog
import io.github.l0gic0l.roulade.video.Comparison
import io.github.l0gic0l.roulade.video.Comparer
import io.github.l0gic0l.roulade.video.Clip
import io.github.l0gic0l.roulade.video.FrequencyScanner
import io.github.l0gic0l.roulade.ui.screens.factsOf
import io.github.l0gic0l.roulade.ui.screens.numbersOf
import io.github.l0gic0l.roulade.video.VideoInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.l0gic0l.roulade.work.Work
import io.github.l0gic0l.roulade.work.Workshop

enum class Screen { Home, Capture, Analyze, Processing, Result, Settings }

/** A video recorded in Roulade, listed on the home screen. */
class Recording(val video: File, val sensors: File?) {
    val date: Date get() = Date(video.lastModified())
    val sizeMb: Float get() = (video.length() + (sensors?.length() ?: 0)) / 1e6f
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    private val store = SettingsStore(app)

    var screen by mutableStateOf(Screen.Home)
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    private val lookStore = LookStore(app.getSharedPreferences("look", Context.MODE_PRIVATE))

    /** The look and motion chosen in Settings. */
    var look by mutableStateOf(lookStore.load())
        private set

    fun changeLook(change: UiPrefs.() -> UiPrefs) {
        look = look.change()
        lookStore.save(look)
    }

    // Settings
    var settings by mutableStateOf(store.loadAnalysis())
        private set
    var captureConfig by mutableStateOf(store.loadCapture())
        private set

    fun updateSettings(s: AnalysisSettings) {
        settings = s
        store.saveAnalysis(s)
    }

    fun updateCapture(c: CaptureConfig) {
        captureConfig = c
        store.saveCapture(c)
    }

    fun resetSettings() {
        val clipFps = settings.captureFps
        updateSettings(AnalysisSettings(captureFps = clipFps))
        clip?.let { fitBandToClip(it) }
    }

    // Library of recordings
    val recordingsDir: File get() = File(context.filesDir, "recordings")
    var recordings by mutableStateOf<List<Recording>>(emptyList())
        private set

    fun refreshRecordings() {
        recordings = (recordingsDir.listFiles { f -> f.extension == "mp4" } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .map { Recording(it, SensorLog.sidecarFor(it).takeIf { s -> s.exists() }) }
    }

    fun deleteRecording(r: Recording) {
        r.video.delete()
        r.sensors?.delete()
        refreshRecordings()
    }

    // Library of results
    private val outcomes = OutcomeStore(File(app.filesDir, "results"))
    var results by mutableStateOf<List<Outcome>>(emptyList())
        private set

    /** Reads a piece of a result and of its clip to compare them. Tests have pictures of their own. */
    internal var compare: suspend (Outcome, Float) -> Comparison = { o, at -> Comparer(context).load(o, o.pairing!!, at) }

    fun refreshResults() { results = outcomes.all() }

    fun deleteResult(o: Outcome) {
        outcomes.delete(o)
        refreshResults()
    }

    /** Looks at a result again. */
    fun openResult(o: Outcome) {
        result = o
        fresh = false
        screen = Screen.Result
    }

    // Current clip
    var clip by mutableStateOf<Clip?>(null)
        private set
    var thumbnail by mutableStateOf<Bitmap?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    fun open(uri: Uri, sensorLog: File? = null, name: String = "Video") {
        loading = true
        viewModelScope.launch {
            try {
                val (info, thumb) = withContext(Dispatchers.IO) { VideoInfo.probe(context, uri) }
                val c = Clip(uri, info, sensorLog, name)
                clip = c
                thumbnail = thumb
                spectrum = null
                forgetPoint()
                fitBandToClip(c)
                screen = Screen.Analyze
            } catch (e: Exception) {
                error = "Couldn't open that video: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                loading = false
            }
        }
    }

    fun openRecording(r: Recording) =
        open(Uri.fromFile(r.video), r.sensors, SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(r.date))

    /** Per-clip defaults: detected frame rate, full length, a band below the Nyquist limit. */
    private fun fitBandToClip(c: Clip) {
        val fps = (c.info.captureFrameRate ?: c.info.frameRate).toDouble()
        var s = settings.copy(captureFps = fps, trimStartS = 0f, trimEndS = null)
        val nyquist = fps / 2
        if (s.highHz >= nyquist) s = s.copy(highHz = round2(nyquist * 0.8))
        if (s.lowHz >= s.highHz) s = s.copy(lowHz = round2(s.highHz / 4))
        updateSettings(s)
    }

    val clipFps: Double get() = settings.captureFps ?: clip?.info?.frameRate?.toDouble() ?: 30.0

    fun applyPreset(p: BandPreset) {
        val nyquist = clipFps / 2
        val high = minOf(p.highHz, round2(nyquist * 0.9))
        val low = minOf(p.lowHz, round2(high / 2))
        updateSettings(settings.copy(lowHz = low, highHz = high))
        if (p.highHz >= nyquist) message = "Clipped to ${AnalysisSettings.fmt(high)} Hz; this clip's frame rate can't show faster motion."
    }

    /** Band around a frequency, e.g. from a spectrum peak or a machine's running speed. */
    fun centreBandOn(hz: Double, widthFraction: Double = 0.15) {
        val nyquist = clipFps / 2
        val high = minOf(hz * (1 + widthFraction), nyquist * 0.95)
        val low = maxOf(0.05, hz * (1 - widthFraction))
        if (low >= high) {
            error = "${AnalysisSettings.fmt(hz)} Hz is too close to this clip's limit of ${AnalysisSettings.fmt(nyquist)} Hz."
            return
        }
        updateSettings(settings.copy(lowHz = round2(low), highHz = round2(high)))
    }

    // Frequency finder
    var spectrum by mutableStateOf<Spectrum?>(null)
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanProgress by mutableFloatStateOf(0f)
        private set

    fun scanFrequencies() {
        val c = clip ?: return
        scanning = true
        scanProgress = 0f
        viewModelScope.launch {
            try {
                spectrum = FrequencyScanner(context).scan(
                    c, clipFps, settings.trimStartS, settings.trimEndS, settings.rejectCameraShake,
                ) { scanProgress = it }
                if (spectrum?.peaks.isNullOrEmpty()) message = "No clear vibration peaks found."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = "Scan failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                scanning = false
            }
        }
    }

    // One point
    /** The place to measure, as fractions of the picture as it is seen, from the left and from the top. */
    var point by mutableStateOf<Offset?>(null)
        private set
    /** The two ends of something in the picture of which the length is known. */
    var known by mutableStateOf<List<Offset>>(emptyList())
        private set
    var knownMm by mutableStateOf<Double?>(null)
    /** Whether the next touches set the ends of a known length, and not the point. */
    var marking by mutableStateOf(false)
        private set
    var pointMotion by mutableStateOf<PointMotion?>(null)
        private set
    /** How far the measuring is, or null when there is none. */
    var pointProgress by mutableStateOf<Float?>(null)
        private set
    private var pointJob: Job? = null

    /** The picture was touched at [at]. */
    fun touchPicture(at: Offset) {
        if (marking) {
            known = if (known.size >= 2) listOf(at) else known + at
            if (known.size == 2) marking = false
        } else {
            pointJob?.cancel()
            point = at
            pointMotion = null
        }
    }

    fun markLength(on: Boolean) {
        marking = on
        known = emptyList()
    }

    /** Millimetres per pixel of the video, once a known length is marked. It holds for what is as far away as that. */
    val mmPerPixel: Double? get() {
        val info = clip?.info ?: return null
        val mm = knownMm?.takeIf { it > 0 } ?: return null
        if (known.size < 2) return null
        val (w, h) = if (info.rotation % 180 == 0) info.width to info.height else info.height to info.width
        val pixels = hypot((known[1].x - known[0].x) * w, (known[1].y - known[0].y) * h)
        return if (pixels < 2) null else mm / pixels
    }

    private fun forgetPoint() {
        pointJob?.cancel()
        point = null
        pointMotion = null
        markLength(false)
        knownMm = null
    }

    fun measurePoint() {
        val c = clip ?: return
        val at = point ?: return
        pointJob?.cancel()
        pointMotion = null
        pointProgress = 0f
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val me = coroutineContext[Job]
            try {
                val found = FrequencyScanner(context).follow(
                    c, at.x, at.y, clipFps, settings.trimStartS, settings.trimEndS, settings.rejectCameraShake,
                ) { if (pointJob === me) pointProgress = it }
                pointMotion = found
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = "Couldn't measure that point: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                if (pointJob === me) pointProgress = null
            }
        }
        pointJob = job
        job.start()
    }

    /** Shares the way of the point as a table. */
    fun sharePointIntent(): Intent? {
        val m = pointMotion ?: return null
        val file = File(context.cacheDir, "point.csv")
        file.writeText(m.csv(mmPerPixel))
        return shareIntent(listOf(file), "text/csv", "Share movement")
    }

    // Processing
    var stage by mutableStateOf("")
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var etaSeconds by mutableStateOf<Int?>(null)
        private set
    /** The result on the screen. */
    var result by mutableStateOf<Outcome?>(null)
        private set
    /** Whether [result] was made just now, from the clip that is still open. */
    var fresh by mutableStateOf(false)
        private set
    /** Where results are in the gallery already, by file. */
    private val saved = HashMap<File, Uri>()

    fun problem(): String? {
        val c = clip ?: return "No video selected."
        return settings.problem(clipFps, c.info.durationMs / 1000f)
    }

    fun start() {
        val c = clip ?: return
        problem()?.let { error = it; return }
        Workshop.start(context, c, settings, clipFps)
    }

    /** Shows how far the work is, and where it led, also when that happened while the app was closed. */
    private fun follow(w: Work?) {
        when (w) {
            null -> return
            is Work.Running -> {
                stage = w.stage
                progress = w.progress
                etaSeconds = w.etaSeconds
                screen = Screen.Processing
                return
            }
            is Work.Done -> {
                result = w.outcome
                fresh = clip != null
                refreshResults()
                screen = Screen.Result
            }
            is Work.Failed -> { error = w.why; screen = if (clip != null) Screen.Analyze else Screen.Home }
            Work.Cancelled -> screen = if (clip != null) Screen.Analyze else Screen.Home
        }
        Workshop.seen()
    }

    init {
        viewModelScope.launch { Workshop.work.collect(::follow) }
    }

    fun cancel() = Workshop.cancel()

    fun saveResult() {
        val video = result?.video ?: return
        viewModelScope.launch {
            try {
                if (video !in saved) saved[video] = withContext(Dispatchers.IO) { copyToGallery(video, "Roulade_amplified") }
                message = "Saved to Movies/Roulade"
            } catch (e: Exception) {
                error = "Couldn't save: ${e.message}"
            }
        }
    }

    fun shareResultIntent(o: Outcome): Intent = shareIntent(listOf(o.video), "video/mp4", "Share amplified video")

    /** Shares the spectrum as a table, for a spreadsheet or a report. */
    fun shareSpectrumIntent(): Intent? {
        val s = spectrum ?: return null
        val file = File(context.cacheDir, "spectrum.csv")
        file.writeText(s.csv())
        return shareIntent(listOf(file), "text/csv", "Share spectrum")
    }

    /** Shares a recording with its sensor CSV, for analysis elsewhere. */
    fun shareRecordingIntent(r: Recording): Intent =
        shareIntent(listOfNotNull(r.video, r.sensors), "*/*", "Share recording and sensor log")

    private fun shareIntent(files: List<File>, type: String, title: String): Intent {
        val uris = ArrayList(files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        send.type = type
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, title)
    }

    private fun copyToGallery(file: File, prefix: String): Uri {
        val resolver = context.contentResolver
        val name = prefix + "_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Roulade")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("MediaStore refused the file")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun round2(v: Double) = Math.round(v * 100) / 100.0
}
