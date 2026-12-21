package com.nerfherder.walkthor.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Say it: hold Select on the games screen and say a game's name. Uses WalkThor's own offline
 * speech model when you've downloaded it (Captions), listening only for the words in your games'
 * names, so it hears them better; otherwise Android's speech recognizer, if the Thor has one.
 * Nothing is recorded or kept: the sound goes straight to the recognizer.
 */
object VoiceSearch {
    enum class Phase { IDLE, STARTING, LISTENING, DONE }

    val phase = MutableStateFlow(Phase.IDLE)
    /** What it's heard so far (lower case). */
    val heard = MutableStateFlow("")
    /** How loud, 0 to 1, for the bars. */
    val level = MutableStateFlow(0f)
    /** Why it couldn't listen, if it couldn't. */
    val problem = MutableStateFlow<String?>(null)

    private const val RATE = 16_000
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopAsked = false
    @Volatile private var record: AudioRecord? = null
    private var speech: SpeechRecognizer? = null

    // The built-in model stays loaded for a little while after, so saying it again is quick.
    private var model: org.vosk.Model? = null
    private var modelPath: String? = null
    private val freeModel = Runnable { runCatching { model?.close() }; model = null; modelPath = null }

    /** Lets the speech model go now (a game's starting). On the main thread. */
    fun release() {
        if (record != null || speech != null) return
        main.removeCallbacks(freeModel)
        freeModel.run()
    }

    /** One choice under what you said: a game, an app or a command, and what A does with it. */
    data class Item(val title: String, val tag: String, val run: () -> Unit)

    /** Starts listening, for [titles] (the games' or apps' names) and [extra] words (commands). */
    fun start(context: Context, titles: List<String>, extra: List<String> = emptyList()) {
        if (phase.value == Phase.STARTING || phase.value == Phase.LISTENING) return
        val app = context.applicationContext
        runCatching { Achievements.saidIt(app) }
        heard.value = ""; level.value = 0f; problem.value = null
        stopAsked = false
        phase.value = Phase.STARTING
        when {
            SpeechModel.isReady(app) -> Thread({ voskLoop(app, titles + extra) }, "WalkThor say it").start()
            SpeechRecognizer.isRecognitionAvailable(app) -> main.post { android(app) }
            else -> {
                problem.value = "To use Say it, download WalkThor’s speech model in Settings › Captions (it works offline)."
                phase.value = Phase.DONE
            }
        }
    }

    /** You let go: it finishes with what it heard. */
    fun finish() {
        stopAsked = true
        main.post { runCatching { speech?.stopListening() } }
    }

    /** B: it stops, and forgets what it heard. */
    fun cancel() {
        stopAsked = true
        runCatching { record?.stop() }
        main.post { runCatching { speech?.cancel(); speech?.destroy() }; speech = null }
        phase.value = Phase.IDLE
        heard.value = ""
        problem.value = null
    }

    /** Done with the result. */
    fun clear() { if (phase.value == Phase.DONE) phase.value = Phase.IDLE }

    /** The words the model can listen for: every word in your games' names, and anything else as unknown. */
    private fun grammar(titles: List<String>): String {
        val words = titles.flatMap { words(it) }.toSortedSet()
        val arr = org.json.JSONArray()
        // Whole names as phrases, then the words on their own (for part of a name).
        titles.map { words(it).joinToString(" ") }.filter { it.isNotBlank() }.distinct().take(2000).forEach { arr.put(it) }
        words.forEach { arr.put(it) }
        arr.put("[unk]")
        return arr.toString()
    }

    @SuppressLint("MissingPermission")
    private fun voskLoop(app: Context, titles: List<String>) {
        main.removeCallbacks(freeModel)
        val path = SpeechModel.dir(app).absolutePath
        val m = runCatching {
            if (model == null || modelPath != path) { runCatching { model?.close() }; model = org.vosk.Model(path); modelPath = path }
            model!!
        }.getOrElse { fail("The speech model couldn’t load (${it.javaClass.simpleName})."); return }
        val rec = runCatching { org.vosk.Recognizer(m, RATE.toFloat(), grammar(titles)) }
            .getOrElse { runCatching { org.vosk.Recognizer(m, RATE.toFloat()) }.getOrNull() }
            ?: run { fail("The speech model couldn’t start."); return }
        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        val mic = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2) }
            .getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            ?: run { rec.close(); fail("Couldn’t use the microphone."); return }
        record = mic
        try {
            mic.startRecording()
            if (stopAsked) return
            phase.value = Phase.LISTENING
            val buf = ShortArray(RATE / 10)
            val started = System.currentTimeMillis()
            var said = ""
            // Until you let go (or 12 seconds, in case the letting go is missed).
            while (!stopAsked && System.currentTimeMillis() - started < 12_000) {
                val n = mic.read(buf, 0, buf.size)
                if (n <= 0) continue
                level.value = loudness(buf, n)
                if (rec.acceptWaveForm(buf, n)) {
                    text(rec.result, "text")?.let { said = (said + " " + it).trim() }
                    heard.value = said
                } else {
                    heard.value = (said + " " + (text(rec.partialResult, "partial") ?: "")).trim()
                }
            }
            if (phase.value == Phase.IDLE) return // cancelled
            text(rec.finalResult, "text")?.let { said = (said + " " + it).trim() }
            heard.value = said.replace("[unk]", "").trim()
            level.value = 0f
            phase.value = Phase.DONE
        } catch (t: Throwable) {
            fail("Listening stopped (${t.javaClass.simpleName}).")
        } finally {
            runCatching { mic.stop() }
            runCatching { mic.release() }
            record = null
            runCatching { rec.close() }
            main.postDelayed(freeModel, 120_000)
        }
    }

    private fun android(app: Context) {
        val onDevice = Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        val sr = runCatching { if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(app) else SpeechRecognizer.createSpeechRecognizer(app) }
            .getOrElse { fail("Android’s speech recognizer couldn’t start."); return }
        speech?.destroy()
        speech = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { if (phase.value == Phase.STARTING) phase.value = Phase.LISTENING }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(code: Int) {
                if (phase.value == Phase.IDLE) return
                if (heard.value.isNotBlank()) { phase.value = Phase.DONE; return }
                fail(when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn’t catch that. Hold Select and try again."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Android’s recognizer needs the internet. WalkThor’s own works offline (Settings › Captions)."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "WalkThor needs the microphone for this."
                    else -> "Couldn’t listen (error $code)."
                })
            }
            override fun onResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard.value = it.lowercase() }
                level.value = 0f
                if (phase.value != Phase.IDLE) phase.value = Phase.DONE
                runCatching { sr.destroy() }
                if (speech === sr) speech = null
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard.value = it.lowercase() }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 10_000L)
        runCatching { sr.startListening(intent) }.onFailure { fail("Couldn’t start listening.") }
        if (stopAsked) runCatching { sr.stopListening() }
    }

    private fun fail(why: String) {
        problem.value = why
        level.value = 0f
        phase.value = Phase.DONE
    }

    private fun loudness(buf: ShortArray, n: Int): Float {
        var sum = 0.0
        for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
        val rms = sqrt(sum / n) / Short.MAX_VALUE
        val db = if (rms <= 0.0) -60.0 else (20 * log10(rms)).coerceIn(-60.0, 0.0)
        return ((db + 50.0) / 45.0).toFloat().coerceIn(0f, 1f)
    }

    private fun text(json: String?, key: String): String? =
        runCatching { org.json.JSONObject(json ?: return null).optString(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    // ---- matching what you said to your games ----

    private val NUMBERS = mapOf(
        "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10",
        "i" to "1", "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10",
    )

    /** A name or what you said as plain words: lower case, no punctuation, numbers as digits. */
    fun words(s: String): List<String> =
        s.lowercase().replace("&", " and ").replace(Regex("[^a-z0-9 ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }

    fun norm(w: String) = NUMBERS[w] ?: w

    private fun close(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length >= 3 && b.startsWith(a)) return true
        if (a.length < 4 || b.length < 4) return false
        // One letter off (what recognizers usually get wrong).
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0; var j = 0; var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++; continue }
            edits++
            if (edits > 1) return false
            when {
                a.length > b.length -> i++
                a.length < b.length -> j++
                else -> { i++; j++ }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    /** How well [said] fits [title]: 0 (not at all) to about 2. */
    fun score(said: String, title: String): Float {
        val s = words(said).map(::norm).filter { it !in setOf("the", "a", "of", "and") }
        val t = words(title).map(::norm)
        if (s.isEmpty() || t.isEmpty()) return 0f
        val hit = s.count { w -> t.any { close(w, it) } }
        if (hit == 0) return 0f
        val covered = t.count { tw -> s.any { close(it, tw) } }
        var score = hit.toFloat() / s.size + 0.6f * covered / t.size
        if (words(title).joinToString(" ").startsWith(words(said).joinToString(" "))) score += 0.3f
        return score
    }

    /** The closest of [items] (by [name]), best first: up to [n]. */
    fun <T> best(said: String, items: List<T>, n: Int = 3, name: (T) -> String): List<T> =
        items.map { it to score(said, name(it)) }.filter { it.second >= 0.5f }.sortedByDescending { it.second }.take(n).map { it.first }
}
