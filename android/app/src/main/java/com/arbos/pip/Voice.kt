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
    if (Minds.isOwn) { if (ways.isEmpty()) return deaf(); way = way.coerceIn(0, ways.lastIndex); return listen(c) }
    if (!useTape && SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) listen(c) else record(c) }
  private fun deaf() { cancel(); Brain.feel(Mood.SHRUG, 3200, "This phone can't turn speech into words for me") }
  /** This recognizer said no: the next one, if there is one and they are still talking. */
  private fun other(c: Context) { drop(); if (way < ways.lastIndex) { way++; if (on) listen(c) else finish() } else { way = 0; if (said.isEmpty() && part.isEmpty()) deaf() else finish() } }
  private fun listen(c: Context) { late?.cancel(); val token = callbacks.begin(); rec = (if (ways.getOrNull(way)?.onDevice != false) SpeechRecognizer.createOnDeviceSpeechRecognizer(c) else SpeechRecognizer.createSpeechRecognizer(c)).apply { setRecognitionListener(object : RecognitionListener {
      override fun onRmsChanged(db: Float) { if (!callbacks.accepts(token)) return; val l = ((db + 1) / 10).coerceIn(0f, 1f); Brain.level += (l - Brain.level) * .5f; peak = max(peak, l) }
      override fun onPartialResults(b: Bundle) { if (!callbacks.accepts(token)) return; part = first(b); Brain.heard = "$said $part".trim() }
      override fun onResults(b: Bundle) { if (!callbacks.accepts(token)) return; said = "$said ${first(b).ifEmpty { part }}".trim(); part = ""; Brain.heard = said; if (on && held) again(c) else finish() }
      override fun onError(e: Int) { if (!callbacks.accepts(token)) return; when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (on && held) again(c) else finish()
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> if (ways.isNotEmpty()) other(c) else { useTape = true; drop(); if (on) record(c) }
        else -> if (ways.isNotEmpty() && System.currentTimeMillis() - began < 1500) other(c) else { drop(); if (ways.isEmpty() && on && System.currentTimeMillis() - began < 1500) record(c) else finish() } } }
      override fun onReadyForSpeech(b: Bundle?) {}; override fun onBeginningOfSpeech() {}; override fun onBufferReceived(b: ByteArray?) {}; override fun onEndOfSpeech() {}; override fun onEvent(t: Int, b: Bundle?) {} }) }; again(c) }
  private fun first(b: Bundle) = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
  private fun again(c: Context) { rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName).also { i -> ways.getOrNull(way)?.let { e -> e.lang?.let { i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }; if (!e.onDevice) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true) } }) }
  private fun record(c: Context) { val f = File(Store.dir("files"), "voice-${Seal.id().take(10)}.ogg"); file = f
    try { val recorder = MediaRecorder(c); tape = recorder; recorder.apply { setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION); setOutputFormat(MediaRecorder.OutputFormat.OGG); setAudioEncoder(MediaRecorder.AudioEncoder.OPUS); setAudioSamplingRate(16000); setAudioEncodingBitRate(28000); setOutputFile(f); prepare(); start() } }
    catch (e: Exception) { on = false; ears?.cancel(); Brain.mood = Mood.IDLE; runCatching { tape?.release() }; tape = null; file = null; f.delete(); Brain.rest(); Brain.status = "The microphone is busy"; return }
    Brain.status = "Listening"; meter = Brain.scope.launch { while (true) { loud(20 * log10(max(tape?.maxAmplitude ?: 0, 20) / 32767f)); delay(40) } } }
  fun end() { if (!on) return; on = false; if (tape != null) return stopTape(true); if (rec == null) return finish()
    rec?.stopListening(); late = Brain.scope.launch { delay(2500); finish() } }
  private fun stopTape(send: Boolean) { meter?.cancel(); val secs = ((System.currentTimeMillis() - began) / 1000f).roundToInt(); val shape = print(); val good = runCatching { tape?.stop() }.isSuccess && System.currentTimeMillis() - began > 700; runCatching { tape?.release() }; tape = null; val f = file; file = null; Brain.mood = Mood.IDLE; Brain.rest()
    if (send && good && f != null) { Brain.held = Held("voice.ogg", "audio/ogg", f, null, shape, max(1, secs)); Brain.tell("") } else { f?.delete(); if (send) Brain.status = "Hold a little longer" } }
  private fun drop() { callbacks.close(); val r = rec; rec = null; runCatching { r?.cancel() }; runCatching { r?.destroy() } }
  private fun finish() { late?.cancel(); on = false; drop(); val secs = ((System.currentTimeMillis() - began) / 1000f).roundToInt(); val shape = print(); val t = said.ifEmpty { part }; said = ""; part = ""; Brain.heard = ""; Brain.mood = Mood.IDLE; Brain.rest(); if (t.isNotEmpty()) Brain.tell(t, shape, max(1, secs)) else Brain.feel(Mood.SHRUG, 1600, "I didn't catch that") }
  fun cancel() { if (!on && rec == null && tape == null) return; on = false; held = false; late?.cancel(); late = null; ears?.cancel(); ears = null; meter?.cancel(); meter = null
    // Invalidate before cancel/destroy: some recognizers deliver a queued final result even after cancellation.
    said = ""; part = ""; drop(); if (tape != null) stopTape(false); file?.delete(); file = null; trace.clear(); peak = 0f; Brain.level = 0f; Brain.heard = ""; Brain.mood = Mood.IDLE; Brain.rest(); Typing.voiceCancelled() }
}
