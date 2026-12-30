package com.arbos.pip

import android.content.Context
import android.media.*
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import kotlin.random.Random

/** Effects go through a SoundPool; the loops are mixed here so they repeat without a gap and can fade, duck and muffle with the state. */
object Sound {
  private const val RATE = 32000; private const val BLOCK = 1024
  private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
  private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build()
  private val ids = HashMap<Int, Int>(); private var app: Context? = null
  @Volatile private var front = false; private var othersPlaying = false; private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val effects = intArrayOf(R.raw.sig_tap, R.raw.sig_say_a, R.raw.sig_say_e, R.raw.sig_say_i, R.raw.sig_say_o, R.raw.sig_say_u, R.raw.sig_key, R.raw.sig_send, R.raw.sig_look, R.raw.sig_hum, R.raw.sig_poke, R.raw.sig_glad, R.raw.sig_no, R.raw.sig_ask, R.raw.sig_shy, R.raw.sig_think, R.raw.sig_yawn, R.raw.sig_wake, R.raw.sig_wow, R.raw.sig_grr, R.raw.sig_sad, R.raw.sig_wink,
    R.raw.sig_dizzy, R.raw.sig_bump, R.raw.sig_flip, R.raw.sig_mail, R.raw.sig_key_ok, R.raw.sig_heart, R.raw.sig_morph, R.raw.sig_charge, R.raw.sig_purr, R.raw.sig_munch, R.raw.sig_lift, R.raw.sig_worry, R.raw.sig_listen, R.raw.sig_giggle, R.raw.sig_sneeze,
    R.raw.life_pebble, R.raw.life_oh, R.raw.life_wobble, R.raw.life_held, R.raw.life_tumble, R.raw.life_lens, R.raw.life_focus, R.raw.life_page, R.raw.life_night, R.raw.life_stretch)

  fun init(c: Context) { if (app != null) return; app = c.applicationContext; effects.forEach { ids[it] = pool.load(app, it, 1) }; follow(); Thread({ runCatching { mix() }.onFailure { android.util.Log.w("PipSound", "Audio isn't available; keeping Pip quiet", it) } }, "pip-mix").apply { priority = Thread.MAX_PRIORITY; isDaemon = true; start() } }
  private var leftAt = -9999L
  /** If something else is already playing, the music stays out of its way. Our own fade-out must not count as "something else". */
  fun resume() { if (android.os.SystemClock.uptimeMillis() - leftAt > 1500) othersPlaying = app?.getSystemService(AudioManager::class.java)?.isMusicActive == true; front = true; pool.autoResume() }
  fun pause() { Singing.stop(); front = false; leftAt = android.os.SystemClock.uptimeMillis(); charging(0f); purring(false); pool.autoPause() }

  /** Nothing sounds while the microphone is open, or Pip would hear himself. */
  fun play(res: Int, vol: Float = 1f, rate: Float = 1f): Int { if (!Brain.sounds || !front || Motion.faceDown || Brain.mood == Mood.HEAR || Singing.active) return 0; return pool.play(ids[res] ?: return 0, vol, vol, 1, 0, rate.coerceIn(.5f, 2f)) }
  val singingAllowed get() = front && !othersPlaying
  fun quietForSinging() { charging(0f); purring(false) }
  fun tap() { play(R.raw.sig_tap, 1f, .94f + Random.nextFloat() * .12f) }

  private var chargeId = 0; private var purrId = 0
  private fun charging(c: Float) {
    if (c > .01f && chargeId == 0 && front && Brain.sounds) chargeId = pool.play(ids[R.raw.sig_charge] ?: 0, .3f, .3f, 2, -1, 1f)
    if (chargeId != 0) { if (c <= .01f || c >= .995f) { pool.stop(chargeId); chargeId = 0 } else { pool.setRate(chargeId, .75f + c * 1.1f); pool.setVolume(chargeId, .25f + .75f * c, .25f + .75f * c) } }
  }
  private fun purring(on: Boolean) { if (on && purrId == 0 && front && Brain.sounds) purrId = pool.play(ids[R.raw.sig_purr] ?: 0, 1f, 1f, 2, -1, 1f) else if (!on && purrId != 0) { pool.stop(purrId); purrId = 0 } }

  /** Watches the shared state, so everything is scored from one place. */
  private fun follow() {
    var before = Brain.mood; var doneAt = 0L; val now = { android.os.SystemClock.uptimeMillis() }
    scope.launch { snapshotFlow { Brain.mood }.drop(1).collect { m -> val was = before; before = m; purring(m == Mood.PURR)
      if (was == Mood.SLEEP && m in listOf(Mood.IDLE, Mood.LISTEN)) play(R.raw.sig_wake)
      when (m) {
        Mood.ASK -> play(R.raw.sig_ask)
        Mood.SHRUG -> play(R.raw.sig_no)
        Mood.THINK -> play(R.raw.sig_think)
        Mood.DIZZY -> play(R.raw.sig_dizzy)
        Mood.SLEEP -> if (!Life.hushYawn) play(R.raw.sig_yawn)
        Mood.WORRY -> play(R.raw.sig_worry)
        Mood.EAT -> play(R.raw.sig_munch)
        Mood.LIFT -> play(R.raw.sig_lift)
        Mood.GLAD -> if (now() - doneAt > 4000 && was != Mood.PURR) play(R.raw.sig_glad)
        else -> {} } } }
    scope.launch { var at = 0L; var drift = 1f; snapshotFlow { Brain.words }.collect { n -> if (Brain.mood != Mood.SPEAK || n !in 1..9998 || now() - at < 62) return@collect; at = now()
      // each vowel has its own sound; the voice starts high, sinks through the sentence, and lifts at a question
      drift = if (Brain.fresh) 1.1f else (drift * .985f).coerceAtLeast(.88f); val lift = if (Brain.mark == '?') 1.12f else if (Brain.mark == '!') 1.07f else 1f; val f = when (Brain.tone) { "excited", "surprised", "happy" -> 1.08f; "sad", "sleepy", "concerned" -> .88f; "tender", "calm", "shy" -> .95f; "annoyed" -> .9f; else -> 1f }
      play(when (Brain.vowel) { 'a' -> R.raw.sig_say_a; 'e' -> R.raw.sig_say_e; 'o' -> R.raw.sig_say_o; 'u' -> R.raw.sig_say_u; else -> R.raw.sig_say_i }, if (Brain.fresh) .95f else .72f + Random.nextFloat() * .12f, drift * lift * f * Speech.pitch(Heart.lean) * (.955f + Random.nextFloat() * .09f)) } }
    scope.launch { snapshotFlow { Brain.touches }.drop(1).collect { val r = (.94f + Random.nextFloat() * .12f) * (1 + (Speech.pitch(Heart.lean) - 1) * .5f)
      when (Brain.reaction) { "boop" -> play(R.raw.sig_poke, .8f, r * 1.15f); "wink" -> play(R.raw.sig_wink, 1f, r); "wince" -> play(R.raw.sig_no, .9f, r * 1.2f); "sneeze" -> play(R.raw.sig_sneeze, 1f, r); "giggle" -> play(R.raw.sig_giggle, 1f, r); "yes" -> play(R.raw.sig_look, 1f, r * .85f); "dodge" -> play(R.raw.sig_wow, .7f, r * 1.3f); "peek", "oneeye" -> play(R.raw.sig_look, 1f, r)
        "yawn" -> play(R.raw.sig_yawn, 1f, r); "nuzzle" -> play(R.raw.sig_shy, .9f, r); "grumble" -> play(R.raw.sig_grr, 1f, r); "lookup" -> play(R.raw.sig_lift, 1f, r); "hop" -> play(R.raw.sig_hum, 1f, r * 1.2f); else -> play(R.raw.sig_poke, .9f, r) } } }
    scope.launch { snapshotFlow { Brain.sentTick }.drop(1).collect { doneAt = now(); play(if (Brain.glyph == "heart") R.raw.sig_heart else R.raw.sig_key_ok) } }
    scope.launch { snapshotFlow { Brain.hue }.drop(1).collect { play(R.raw.sig_morph) } }
    scope.launch { snapshotFlow { Brain.charge }.collect { charging(it) } }
    scope.launch { var o = -1; snapshotFlow { Brain.typed }.collect { n -> if (n > 0 && n != o) play(R.raw.sig_key, .9f, if (n < o) .8f else .95f + (n % 5) * .05f); o = n } }
    scope.launch { snapshotFlow { Brain.log.lastOrNull { it.mine }?.id }.drop(1).collect { if (it != null) play(R.raw.sig_send) } }
    scope.launch { snapshotFlow { Brain.tour }.collect { i -> when (i) { 1, 2 -> play(R.raw.sig_look, 1f, if (i == 1) .9f else 1.15f); 3 -> play(R.raw.sig_glad); 4 -> play(R.raw.sig_wow); 5 -> play(R.raw.sig_grr); 6 -> play(R.raw.sig_wink); 7 -> play(R.raw.sig_sad); 8 -> play(R.raw.sig_dizzy); 9 -> play(R.raw.sig_heart) } } }
  }

  // ---- loops
  private class Loop(val res: Int) { @Volatile var pcm: ShortArray? = null; var pos = 0; var gain = 0f; var asked = false }
  private val tune = Loop(R.raw.mus_signal); private val wait = Loop(R.raw.amb_wait); private val loops = listOf(tune, wait)
  private fun want(l: Loop): Float { val m = Brain.mood; if (!front || Motion.faceDown || m == Mood.HEAR || Voice.playing != null || Singing.active) return 0f; val asking = Brain.ask != null
    return if (l == tune) { if (Brain.music && !othersPlaying) .42f * (if (asking) .30f else if (m == Mood.SPEAK) .72f else if (m == Mood.SLEEP) .6f else 1f) else 0f } else if (Brain.sounds && asking && Brain.charge < .01f) .36f else 0f }
  private fun mix() {
    val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
    val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
      .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(max(min, BLOCK * 4 * 3)).build()
    val acc = FloatArray(BLOCK * 2); val out = ShortArray(BLOCK * 2); var open = 1f; var fl = 0f; var fr = 0f
    while (true) {
      val gs = loops.map(::want)
      loops.forEachIndexed { i, l -> if (gs[i] > 0 && !l.asked) { l.asked = true; Thread { runCatching { l.pcm = decode(l.res) }.onFailure { android.util.Log.e("PipSound", "loop", it) } }.start() } }
      if (loops.all { it.gain < .0008f } && gs.all { it == 0f }) { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause(); Thread.sleep(60); continue }
      if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
      acc.fill(0f)
      val muffle = if (Brain.ask != null) .10f else if (Brain.mood == Mood.SLEEP) .14f else 1f; val o1 = open + (muffle - open) * .05f
      loops.forEachIndexed { i, l -> val p = l.pcm ?: return@forEachIndexed; val a = l.gain; val sp = if (!front || Motion.faceDown || Brain.mood == Mood.HEAR || Singing.active) .3f else if (gs[i] > a) .022f else .045f
        val b = a + (gs[i] - a) * sp; l.gain = if (b < .0008f && gs[i] == 0f) 0f else b; if (a == 0f && b == 0f) return@forEachIndexed
        val filter = l == tune; var pos = l.pos
        for (n in 0 until BLOCK) { val u = n / BLOCK.toFloat(); val g = a + (b - a) * u; var x = p[pos].toFloat(); var y = p[pos + 1].toFloat(); pos += 2; if (pos >= p.size) pos = 0
          if (filter) { val k = open + (o1 - open) * u; fl += (x - fl) * k; fr += (y - fr) * k; x = fl; y = fr }
          acc[n * 2] += x * g; acc[n * 2 + 1] += y * g }
        l.pos = pos }
      open = o1
      for (n in out.indices) out[n] = acc[n].coerceIn(-32767f, 32767f).toInt().toShort()
      track.write(out, 0, out.size)
    }
  }
  private fun decode(res: Int): ShortArray {
    val fd = app!!.resources.openRawResourceFd(res); val ex = MediaExtractor().apply { setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }; ex.selectTrack(0); val f = ex.getTrackFormat(0)
    val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); c.configure(f, null, null, 0); c.start()
    val total = (f.getLong(MediaFormat.KEY_DURATION) * RATE / 1e6).roundToInt() * 2; var pcm = ShortArray(total + 8192); var n = 0; val info = MediaCodec.BufferInfo(); var ended = false
    while (true) {
      if (!ended) { val i = c.dequeueInputBuffer(5000); if (i >= 0) { val k = ex.readSampleData(c.getInputBuffer(i)!!, 0); if (k < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); ended = true } else { c.queueInputBuffer(i, 0, k, ex.sampleTime, 0); ex.advance() } } }
      val o = c.dequeueOutputBuffer(info, 5000)
      if (o >= 0) { val s = c.getOutputBuffer(o)!!.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer(); val k = info.size / 2; if (n + k > pcm.size) pcm = pcm.copyOf((n + k) * 5 / 4); s.get(pcm, n, k); n += k; c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break }
    }
    c.stop(); c.release(); ex.release(); fd.close(); android.util.Log.i("PipSound", "loop ready ${n / 2} frames, expected ${total / 2}"); return pcm.copyOf(n and 1.inv())
  }
}
