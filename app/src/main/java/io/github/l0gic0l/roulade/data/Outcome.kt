package io.github.l0gic0l.roulade.data

import java.io.File
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject

/** The first frame of a result is that at [startUs] of its clip, and a second of the result is [speed] seconds of it. [zoom] is the part of the width that stabilising left. */
data class Pairing(val startUs: Long, val speed: Float, val zoom: Float, val rotation: Int)

/**
 * A finished video and what was done to make it. The words are kept as they were shown, so that an old one still
 * reads right when a later version has other settings.
 */
class Outcome(
    val video: File,
    /** What the clip was called. */
    val name: String,
    val date: Date,
    /** Width by height as it is seen. */
    val aspect: Float,
    /** The numbers that matter, by name. */
    val numbers: List<Pair<String, String>>,
    val facts: List<String>,
    val notes: List<String>,
    /** The clip it was made from, and its shape. It may be gone, or closed to the app by now. */
    val source: String,
    val sourceAspect: Float,
    /** How its frames belong to those of the clip. Null for a result from before 0.9, and for one that shows both already. */
    val pairing: Pairing? = null,
) {
    val sizeMb: Float get() = video.length() / 1e6f
}

/** The finished videos, each with a file of its own beside it that says how it was made. */
class OutcomeStore(private val dir: File) {
    /** Moves [made] in with the others. */
    fun add(made: File, name: String, aspect: Float, numbers: List<Pair<String, String>>, facts: List<String>, notes: List<String>, source: String, sourceAspect: Float, pairing: Pairing? = null, now: Long = System.currentTimeMillis()): Outcome {
        dir.mkdirs()
        var id = now
        while (File(dir, "$id.mp4").exists()) id++
        val video = File(dir, "$id.mp4")
        val text = JSONObject()
            .put("name", name).put("date", now).put("aspect", aspect.toDouble())
            .put("numbers", JSONArray(numbers.map { JSONArray(listOf(it.first, it.second)) }))
            .put("facts", JSONArray(facts)).put("notes", JSONArray(notes)).put("source", source).put("sourceAspect", sourceAspect.toDouble())
        pairing?.let { text.put("pairing", JSONObject().put("start", it.startUs).put("speed", it.speed.toDouble()).put("zoom", it.zoom.toDouble()).put("rotation", it.rotation)) }
        about(video).writeText(text.toString())
        if (!made.renameTo(video)) {
            try { made.copyTo(video) } catch (e: Exception) { video.delete(); about(video).delete(); throw e }
            made.delete()
        }
        return Outcome(video, name, Date(now), aspect, numbers, facts, notes, source, sourceAspect, pairing)
    }

    /** Newest first. One without words, or with some that cannot be read, is left out. */
    fun all(): List<Outcome> = (dir.listFiles { f -> f.extension == "mp4" } ?: emptyArray()).mapNotNull { runCatching { read(it) }.getOrNull() }.sortedByDescending { it.date }

    fun delete(o: Outcome) {
        o.video.delete()
        about(o.video).delete()
    }

    private fun read(video: File): Outcome {
        val o = JSONObject(about(video).readText())
        fun lines(key: String) = o.getJSONArray(key).let { a -> (0 until a.length()).map(a::getString) }
        val numbers = o.getJSONArray("numbers").let { a -> (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } } }
        val pairing = o.optJSONObject("pairing")?.let { Pairing(it.getLong("start"), it.getDouble("speed").toFloat(), it.getDouble("zoom").toFloat(), it.getInt("rotation")) }
        return Outcome(video, o.getString("name"), Date(o.getLong("date")), o.getDouble("aspect").toFloat(), numbers, lines("facts"), lines("notes"), o.getString("source"), o.getDouble("sourceAspect").toFloat(), pairing)
    }

    private fun about(video: File) = File(video.parentFile, video.nameWithoutExtension + ".json")
}
