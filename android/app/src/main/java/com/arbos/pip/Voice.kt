package com.arbos.pip

import android.content.*
import android.media.*
import android.os.Bundle
import android.speech.*
import kotlinx.coroutines.*
import androidx.compose.runtime.*
import java.io.File
import kotlin.math.*

/** Hold to talk. The phone turns speech into text by itself when it can; otherwise the recording goes to the agent, sealed like everything else.
 * Just Pip has no agent to listen, so there it tries the phone's other recognizers instead (HearingWays) and never keeps a recording. */
object Voice {
  var on = false; private set
  private var rec: SpeechRecognizer? = null; private var tape: MediaRecorder? = null; private var file: File? = null; private var meter: Job? = null; private var late: Job? = null
  private val callbacks = CaptureGate()
  private var held = false; private var said = ""; private var part = ""; private var began = 0L
  /** Send by itself after a real silence, or only when they press Send. */
  var byItself: Boolean get() = Store.prefs.getBoolean("voiceAuto", true); set(v) = Store.prefs.edit().putBoolean("voiceAuto", v).apply()
  /** The lights still burning before it is sent; null while they talk. */
  var lights by mutableStateOf<Int?>(null); private set
  private var word = 0L; private var stumbles = 0; private var watch: Job? = null
  private val words get() = "$said $part".trim()
  /** Watches the quiet while the phone turns speech into text. Holding the button, or pressing Send yourself, never ends on its own. */
  private fun attend() { watch?.cancel(); word = System.currentTimeMillis(); lights = null; watch = Brain.scope.launch { while (on) { delay(60); val quiet = System.currentTimeMillis() - word
    if (held) continue; if (words.isEmpty()) { if (quiet > if (byItself) Patience.EMPTY else 60_000L) { finish(); break }; continue }
    if (!byItself) continue; val n = Patience.lights(quiet, words); if (n != lights) lights = n; if (n == 0) { if (part.isEmpty()) finish() else end(); break } } } }
  /** Just Pip's recognizers, and the one that last worked since the app started. Empty when an agent can take a recording. */
  private var ways = emptyList<Ear>(); private var way = 0
  private var useTape: Boolean get() = Store.prefs.getBoolean("tape", false); set(v) = Store.prefs.edit().putBoolean("tape", v).apply()

  /** How loud it has been, a step every STEP ms, newest last. The screen draws it, and what is left of it becomes the print on the message. */
  const val STEP = 80L; val trace = ArrayList<Float>(); var stepAt = 0L; private set
  val holding get() = held; val secs get() = if (on) ((System.currentTimeMillis() - began) / 1000).toInt() else 0
  private var ears: Job? = null; private var floor = -52f; private var roof = -20f; private var peak = 0f
  private fun loud(db: Float) { floor = if (db < floor) floor + (db - floor) * .3f else floor + (db - floor) * .004f; roof = if (db > roof) roof + (db - roof) * .4f else max(roof - .02f, floor + 24)
    // measured against his own loudest and quietest, so a soft voice and a loud one both fill the bars, with room for the difference between syllables
    val l = ((db - floor - 5) / (roof - floor - 5)).coerceIn(0f, 1f).pow(2.1f); Brain.level += (l - Brain.level) * if (l > Brain.level) .65f else .42f; peak = max(peak, Brain.level) }
  private fun follow() { trace.clear(); peak = 0f; floor = -52f; roof = -20f; stepAt = System.currentTimeMillis(); ears?.cancel(); ears = Brain.scope.launch { while (true) { delay(STEP); trace.add(max(peak, Brain.level)); peak = 0f; stepAt = System.currentTimeMillis() } } }
  /** The whole recording in 36 bars, the loudest one full height. */
  private fun print(): String? { ears?.cancel(); if (trace.size < 6) return null; val n = 36; val b = List(n) { i -> val a = i * trace.size / n; trace.subList(a, max(a + 1, (i + 1) * trace.size / n)).let { x -> (x.max() + x.average().toFloat()) / 2 } }; val top = max(b.max(), .15f); return b.joinToString("") { (it / top * 9).roundToInt().coerceIn(0, 9).toString() } }

  // ---- hearing it again
  var playing by mutableStateOf<String?>(null); private set
  private var player: MediaPlayer? = null
  val heardOf get() = player?.let { p -> runCatching { p.currentPosition / p.duration.coerceAtLeast(1).toFloat() }.getOrDefault(0f) } ?: 0f
  fun replay(m: Msg) { Singing.stop(); val was = playing; hush(); val f = m.file ?: return; if (was == m.id) return
    player = runCatching { MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); setDataSource(f); setOnCompletionListener { hush() }; prepare(); start() } }.getOrNull(); if (player != null) playing = m.id else Brain.status = "I can't play that one" }
  fun hush() { player?.release(); player = null; playing = null }

  fun begin(c: Context, hold: Boolean) { if (on) return; Singing.stop(); hush(); on = true; held = hold; said = ""; part = ""; Brain.heard = ""; Brain.level = 0f; began = System.currentTimeMillis(); follow(); Sound.play(R.raw.sig_listen); Brain.mood = Mood.HEAR; Brain.status = "Listening"
    ways = if (Minds.isOwn) HearingWays.ways(java.util.Locale.getDefault(), SpeechRecognizer.isOnDeviceRecognitionAvailable(c), SpeechRecognizer.isRecognitionAvailable(c)) else emptyList()
    if (Minds.isOwn) { if (ways.isEmpty()) return deaf(); way = way.coerceIn(0, ways.lastIndex); attend(); return listen(c) }
    if (!useTape && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) { attend(); listen(c) } else record(c) }
  private fun heard() { word = System.currentTimeMillis(); if (lights != null) lights = null }
  private fun deaf() { cancel(); Brain.feel(Mood.SHRUG, 3200, "This phone can't turn speech into words for me") }
  /** This recognizer said no: the next one, if there is one and they are still talking. */
  private fun other(c: Context) { drop(); if (way < ways.lastIndex) { way++; if (on) listen(c) else finish() } else { way = 0; if (said.isEmpty() && part.isEmpty()) deaf() else finish() } }
  private fun listen(c: Context) { late?.cancel(); val token = callbacks.begin(); rec = (if (ways.getOrNull(way)?.onDevice != false) SpeechRecognizer.createOnDeviceSpeechRecognizer(c) else SpeechRecognizer.createSpeechRecognizer(c)).apply { setRecognitionListener(object : RecognitionListener {
      override fun onRmsChanged(db: Float) { if (!callbacks.accepts(token)) return; val l = ((db + 1) / 10).coerceIn(0f, 1f); Brain.level += (l - Brain.level) * .5f; peak = max(peak, l) }
      override fun onPartialResults(b: Bundle) { if (!callbacks.accepts(token)) return; val p = first(b); if (p != part && p.isNotEmpty()) heard(); part = p; Brain.heard = words }
      override fun onResults(b: Bundle) { if (!callbacks.accepts(token)) return; take(b); if (on) again(c) else finish() }
      // One long session in pieces, where the phone can: nothing is lost between two sentences.
      override fun onSegmentResults(b: Bundle) { if (callbacks.accepts(token)) take(b) }
      override fun onEndOfSegmentedSession() { if (!callbacks.accepts(token)) return; if (on) again(c) else finish() }
      override fun onError(e: Int) { if (!callbacks.accepts(token)) return; when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { keep(); if (on) again(c) else finish() }
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> if (ways.isNotEmpty()) other(c) else { useTape = true; drop(); if (on) { watch?.cancel(); lights = null; record(c) } }
        else -> if (ways.isNotEmpty() && System.currentTimeMillis() - began < 1500) other(c) else { keep(); drop(); if (ways.isEmpty() && on && System.currentTimeMillis() - began < 1500) { watch?.cancel(); record(c) } else if (on && stumbles++ < 4) Brain.scope.launch { delay(180); if (on && rec == null) listen(c) } else finish() } } }
      override fun onReadyForSpeech(b: Bundle?) {}; override fun onBeginningOfSpeech() {}; override fun onBufferReceived(b: ByteArray?) {}; override fun onEndOfSpeech() {}; override fun onEvent(t: Int, b: Bundle?) {} }) }; again(c) }
  private fun take(b: Bundle) { val t = first(b).ifEmpty { part }; if (t.isNotEmpty() && t != part) heard(); said = "$said $t".trim(); part = ""; stumbles = 0; Brain.heard = said }
  /** The recognizer gave up mid-sentence: what it had understood so far still counts. */
  private fun keep() { said = words; part = ""; Brain.heard = said }
  private fun first(b: Bundle) = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
  private fun again(c: Context) { rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName)
    // Asked to wait out a pause; whether it does differs per phone, so Pip keeps his own time as well (Patience).
    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 8000).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 8000)
    .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS).also { i -> ways.getOrNull(way)?.let { e -> e.lang?.let { i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }; if (!e.onDevice) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true) } }) }
  private fun record(c: Context) { val f = File(Store.dir("files"), "voice-${Seal.id().take(10)}.ogg"); file = f
    try { val recorder = MediaRecorder(c); tape = recorder; recorder.apply { setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION); setOutputFormat(MediaRecorder.OutputFormat.OGG); setAudioEncoder(MediaRecorder.AudioEncoder.OPUS); setAudioSamplingRate(16000); setAudioEncodingBitRate(28000); setOutputFile(f); prepare(); start() } }
    catch (e: Exception) { on = false; ears?.cancel(); Brain.mood = Mood.IDLE; runCatching { tape?.release() }; tape = null; file = null; f.delete(); Brain.rest(); Brain.status = "The microphone is busy"; return }
    Brain.status = "Listening"; meter = Brain.scope.launch { while (true) { loud(20 * log10(max(tape?.maxAmplitude ?: 0, 20) / 32767f)); delay(40) } } }
  fun end() { if (!on) return; on = false; lights = null; if (tape != null) return stopTape(true); if (rec == null) return finish()
    rec?.stopListening(); late = Brain.scope.launch { delay(2500); finish() } }
  private fun stopTape(send: Boolean) { meter?.cancel(); val secs = ((System.currentTimeMillis() - began) / 1000f).roundToInt(); val shape = print(); val good = runCatching { tape?.stop() }.isSuccess && System.currentTimeMillis() - began > 700; runCatching { tape?.release() }; tape = null; val f = file; file = null; Brain.mood = Mood.IDLE; Brain.rest()
    if (send && good && f != null) { Brain.held = Held("voice.ogg", "audio/ogg", f, null, shape, max(1, secs)); Brain.tell("") } else { f?.delete(); if (send) Brain.status = "Hold a little longer" } }
  private fun drop() { callbacks.close(); val r = rec; rec = null; runCatching { r?.cancel() }; runCatching { r?.destroy() } }
  private fun finish() { late?.cancel(); on = false; lights = null; drop(); val secs = ((System.currentTimeMillis() - began) / 1000f).roundToInt(); val shape = print(); val t = words; said = ""; part = ""; Brain.heard = ""; Brain.mood = Mood.IDLE; Brain.rest(); if (t.isNotEmpty()) Brain.tell(t, shape, max(1, secs)) else Brain.feel(Mood.SHRUG, 1600, "I didn't catch that") }
  fun cancel() { if (!on && rec == null && tape == null) return; on = false; held = false; lights = null; watch?.cancel(); late?.cancel(); late = null; ears?.cancel(); ears = null; meter?.cancel(); meter = null
    // Invalidate before cancel/destroy: some recognizers deliver a queued final result even after cancellation.
    said = ""; part = ""; drop(); if (tape != null) stopTape(false); file?.delete(); file = null; trace.clear(); peak = 0f; Brain.level = 0f; Brain.heard = ""; Brain.mood = Mood.IDLE; Brain.rest(); Typing.voiceCancelled() }
}
