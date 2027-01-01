package io.github.l0gic0l.roulade.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.data.Pairing
import io.github.l0gic0l.roulade.dsp.Spectrum
import io.github.l0gic0l.roulade.ui.screens.factsOf
import io.github.l0gic0l.roulade.ui.screens.numbersOf
import io.github.l0gic0l.roulade.stab.SensorLog
import io.github.l0gic0l.roulade.stab.SyncResult
import io.github.l0gic0l.roulade.video.AmplifyReport
import io.github.l0gic0l.roulade.video.Clip
import io.github.l0gic0l.roulade.video.VideoInfo
import java.io.File
import kotlin.math.abs
import kotlin.math.exp

/** Two recordings that are only names and sizes: nothing in them can be played. */
fun writeSampleRecordings(app: Application) {
    val dir = File(app.filesDir, "recordings").apply { mkdirs() }
    listOf(1_760_000_000_000L to 8_400_000, 1_759_000_000_000L to 21_300_000).forEachIndexed { i, (date, size) ->
        val video = File(dir, "sample$i.mp4").apply { writeBytes(ByteArray(size)); setLastModified(date) }
        if (i == 0) SensorLog.sidecarFor(video).writeText("")
    }
}

/** A drawn picture of a footbridge in place of a first frame. */
private fun samplePicture(): Bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888).also {
    val c = Canvas(it)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    c.drawColor(Color.rgb(176, 200, 214))
    c.drawRect(0f, 400f, 960f, 540f, p.apply { color = Color.rgb(96, 122, 110) })
    c.drawRect(0f, 300f, 960f, 324f, p.apply { color = Color.rgb(90, 84, 80) })
    p.strokeWidth = 6f
    for (x in 0..960 step 60) c.drawLine(x.toFloat(), 230f, x.toFloat(), 300f, p)
    c.drawLine(0f, 230f, 960f, 230f, p)
    for (x in listOf(220f, 720f)) c.drawRect(x, 324f, x + 36f, 470f, p)
}

private fun AppViewModel.set(name: String, value: Any) =
    AppViewModel::class.java.declaredMethods.first { it.name == name }.apply { isAccessible = true }.invoke(this, value)

/** Processing, two thirds of the way. */
fun AppViewModel.showSampleProgress() {
    set("setStage", "Amplifying")
    set("setProgress", 0.66f)
    set("setEtaSeconds", 41)
}

/** A finished run of [showSampleClip]; there is no video to play. */
fun AppViewModel.showSampleResult(source: String = "file:///sample.mp4") {
    val report = AmplifyReport(1280, 720, 372, true, SyncResult(-35f, 0.91f, true, 0, 1f, 1f, 1f), 3.4f, emptyList())
    set("setResult", Outcome(File("sample.mp4"), "Footbridge", java.util.Date(1_760_000_000_000L), 16f / 9, numbersOf(report, settings), factsOf(report, settings, clipFps), report.notes, source, 16f / 9, Pairing(0, 1f, 1f, 0)))
    set("setFresh", true)
    screen = Screen.Result
}

/** Opens a made-up clip with a sensor log and a spectrum with two peaks, without reading any video. */
fun AppViewModel.showSampleClip() {
    set("setClip", Clip(Uri.parse("file:///sample.mp4"), VideoInfo(1920, 1080, 0, 12_400, 60f, null), File("sample.csv"), "Footbridge"))
    set("setThumbnail", samplePicture())
    val hz = FloatArray(300) { it / 10f }
    set("setSpectrum", Spectrum(hz, FloatArray(300) { i -> (exp(-abs(hz[i] - 2.1f) * 6) + 0.2f * exp(-abs(hz[i] - 6.4f) * 5) + 0.0004f).coerceAtMost(1f) }, listOf(2.1f, 6.4f)))
    screen = Screen.Analyze
}

/** The footbridge as it is and as it is when amplified, which here only tilts it. */
fun sampleComparison() = io.github.l0gic0l.roulade.video.Comparison(List(4) { i ->
    val p = samplePicture()
    p to Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.rgb(176, 200, 214)); rotate(4f + i, 480f, 270f); drawBitmap(p, 0f, 0f, null) } }
}, 33f)

/** A point on the hand rail that was measured, with a known length beside it. */
fun AppViewModel.showSamplePoint() {
    touchPicture(androidx.compose.ui.geometry.Offset(0.5f, 0.555f))
    val r = java.util.Random(1)
    fun s(hz: Double, i: Int) = kotlin.math.sin(2 * Math.PI * hz * i / 60)
    set("setPointMotion", io.github.l0gic0l.roulade.dsp.PointMotion.of(
        FloatArray(600) { i -> (0.09 * s(6.4, i) + 0.03 * r.nextGaussian()).toFloat() },
        FloatArray(600) { i -> (0.62 * s(2.1, i) + 0.03 * r.nextGaussian()).toFloat() }, 60.0,
    ))
}
