package io.github.l0gic0l.roulade.work

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.data.OutcomeStore
import io.github.l0gic0l.roulade.ui.screens.factsOf
import io.github.l0gic0l.roulade.ui.screens.numbersOf
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.video.AmplifyReport
import io.github.l0gic0l.roulade.video.Clip
import io.github.l0gic0l.roulade.video.VideoAmplifier
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the processing of a clip stands. */
sealed interface Work {
    data class Running(val stage: String, val progress: Float, val etaSeconds: Int?) : Work
    data class Done(val outcome: Outcome) : Work
    data class Failed(val why: String) : Work
    data object Cancelled : Work
}

/**
 * Processes one clip at a time. It belongs to the app and not to a screen, so it goes on when the app is left.
 * [WorkshopService] keeps the phone from ending it.
 */
object Workshop {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = MutableStateFlow<Work?>(null)
    /** The latest work, or null when there is none, or when its end has been [seen]. */
    val work: StateFlow<Work?> = state.asStateFlow()
    /** How the latest work ended, also after that was [seen]. */
    var ending: Work? = null
        private set
    private var job: Job? = null

    /** Whether the app is on the screen. If not, a notice says when the work is done. */
    @Volatile var watched = false

    internal var amplify: suspend (Context, Clip, AnalysisSettings, File, (String, Float) -> Unit) -> AmplifyReport =
        { context, clip, settings, to, tell -> VideoAmplifier(context).amplify(clip, settings, to, tell) }

    fun start(app: Context, clip: Clip, settings: AnalysisSettings, fps: Double) {
        if (job?.isActive == true) return
        ending = null
        state.value = Work.Running("Starting", 0f, null)
        val began = SystemClock.elapsedRealtime()
        job = scope.launch {
            val end = try {
                val made = File(app.cacheDir, "amplified.mp4")
                val report = amplify(app, clip, settings, made) { stage, p ->
                    val elapsed = (SystemClock.elapsedRealtime() - began) / 1000.0
                    state.value = Work.Running(stage, p, if (p > 0.03f) ((elapsed / p) - elapsed).toInt().coerceAtLeast(0) else null)
                }
                Work.Done(withContext(Dispatchers.IO) { keep(app, made, clip, settings, fps, report) })
            } catch (e: CancellationException) {
                stopped ?: Work.Cancelled
            } catch (e: OutOfMemoryError) {
                Work.Failed("Ran out of memory. Pick a lower output resolution or filter order.")
            } catch (e: Throwable) {
                Work.Failed("Processing failed: ${e.message ?: e.javaClass.simpleName}")
            }
            stopped = null
            ending = end
            state.value = end
        }
        // The app is on the screen now, so this is allowed. Should Android refuse all the same, the work goes on for as long as the app is open.
        runCatching { app.startService(Intent(app, WorkshopService::class.java)) }
    }

    private var stopped: Work.Failed? = null

    /** Ends the work, as a failure if there is a reason [why]. */
    fun cancel(why: String? = null) {
        if (job?.isActive != true) return
        stopped = why?.let { Work.Failed(it) }
        job?.cancel()
    }

    /** The end of the work has been shown. */
    fun seen() { if (state.value !is Work.Running) state.value = null }

    private fun keep(app: Context, made: File, c: Clip, s: AnalysisSettings, fps: Double, r: AmplifyReport): Outcome = OutcomeStore(File(app.filesDir, "results")).add(
        made, c.name,
        aspect = if (c.info.rotation % 180 == 0) r.width.toFloat() / r.height else r.height.toFloat() / r.width,
        numbers = numbersOf(r, s), facts = factsOf(r, s, fps), notes = r.notes,
        source = c.uri.toString(), sourceAspect = c.info.displayAspect, pairing = r.pairing,
    )
}
