package com.arbos.pip

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlin.math.max

/** Explicit, local performances only. Losing focus never queues or resumes a song. Main-thread owner. */
object Singing {
  var active by mutableStateOf(false); private set
  var last by mutableStateOf<SingScore?>(null); private set
  private var job: Job? = null
  private var watch: Job? = null
  private var track: AudioTrack? = null
  private var focus: AudioFocusRequest? = null
  @Volatile private var generation = 0L
  private val next = IntArray(SingStyle.entries.size)
  private val manager get() = Store.app.getSystemService(AudioManager::class.java)
  private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
  val seconds get() = if (active) runCatching { (track?.playbackHeadPosition ?: 0).toDouble() / SingSynth.RATE }.getOrDefault(0.0) else 0.0
  private fun sceneLine(line: String) { (Play.scene as? Sing)?.line = line }
  private fun gate() = SingGate(front = Brain.front, sounds = Brain.sounds,
    recording = Voice.on || Brain.mood == Mood.HEAR, faceDown = Motion.faceDown,
    covered = Brain.covered || Brain.focus != null, question = Brain.ask != null,
    busy = Brain.busy || Play.news || Brain.mood in listOf(Mood.SPEAK, Mood.THINK), voicePlaying = Voice.playing != null)

  /** Called before either mind or transport sees text. Attachments never enter this route. */
  fun request(text: String): Boolean {
    val command = SingIntent.parse(text, Play.scene is Sing)
    if (command == null) { stop(); return false }
    when (command) {
      is SingCommand.Start -> { Play.open("sing"); start(command.style) }
      SingCommand.Stop -> { stop(); if (Play.scene is Sing) sceneLine("All quiet.") else Brain.jot("All quiet." ) }
      SingCommand.Replay -> replay()
    }
    return true
  }
  fun start(style: SingStyle) {
    val v = next[style.ordinal]
    next[style.ordinal] = (v + 1) % SingScore.VARIATIONS
    perform(SingScore.make(style, v))
  }
  fun replay() { last?.let(::perform) ?: sceneLine("Pick a little song first.") }

  private fun perform(score: SingScore) {
    stop()
    if (Play.scene !is Sing || Play.leaving) return
    if (!gate().allowed) {
      sceneLine(if (!Brain.sounds) "My sounds are off. I'll wait." else "I'll wait until it's quiet.")
      return
    }
    // Sound remembers other apps at resume, excluding Pip's own background loop.
    if (!Sound.singingAllowed) { sceneLine("Something else is playing. I'll wait."); return }
    val am = manager ?: run { sceneLine("My voice needs a moment. Try again?"); return }
    val token = generation
    val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(false)
      .setOnAudioFocusChangeListener({ change ->
        if (generation == token && change != AudioManager.AUDIOFOCUS_GAIN) {
          stop(); sceneLine("I'll pause here. Tap Replay when you're ready.")
        }
      }, Handler(Looper.getMainLooper())).build()
    if (am.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
      sceneLine("I'll wait until it's quiet."); return
    }
    focus = request; last = score; active = true
    Sound.quietForSinging()
    sceneLine(when (score.style) {
      SingStyle.YODEL -> "Yo-loo! Here goes…"
      SingStyle.OPERA -> "A tiny voice. A very big feeling."
      SingStyle.SCAT -> "Ba-doo, bi-bop… my kind of words."
      SingStyle.LULLABY -> "A little softer, then."
    })
    watch = Brain.scope.launch {
      while (active && generation == token) {
        if (!gate().allowed || Play.scene !is Sing || Play.leaving) {
          stop(); sceneLine(if (!Brain.sounds) "My sounds are off. I'll wait." else "I'll pause here. Tap Replay when you're ready."); break
        }
        delay(20)
      }
    }
    job = Brain.scope.launch {
      var local: AudioTrack? = null
      try {
        val pcm = withContext(Dispatchers.Default) { SingSynth.render(score) }
        ensureActive()
        if (generation != token || !gate().allowed) return@launch
        val min = AudioTrack.getMinBufferSize(SingSynth.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0)
        val output = AudioTrack.Builder().setAudioAttributes(attributes)
          .setAudioFormat(AudioFormat.Builder().setSampleRate(SingSynth.RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
          .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(max(min, 3840)).build()
        local = output; track = output
        val aheadLimit = max(1920, output.setStartThresholdInFrames(640))
        output.play()
        withTimeout((score.duration * 1000).toLong() + 3000) { withContext(Dispatchers.IO) {
          var at = 0
          while (isActive && generation == token && at < pcm.size) {
            // About 60 ms ahead, or the hardware's required start threshold if it clamps higher.
            val room = aheadLimit - (at - output.playbackHeadPosition)
            if (room > 0) {
              val n = output.write(pcm, at, minOf(640, room, pcm.size - at), AudioTrack.WRITE_NON_BLOCKING)
              check(n >= 0) { "Audio write refused" }; at += n
            }
            delay(8)
          }
          while (isActive && generation == token && output.playbackHeadPosition < pcm.size) delay(12)
        } }
        if (generation == token) sceneLine(if (score.style == SingStyle.OPERA) "Phew. Did I reach the back row?" else "That's my little song.")
      } catch (_: TimeoutCancellationException) {
        if (generation == token) sceneLine("My voice got tangled. Try again?")
      } catch (e: CancellationException) { throw e
      } catch (_: Exception) {
        if (generation == token) sceneLine("My voice got tangled. Try again?")
      } finally {
        runCatching { local?.pause() }; runCatching { local?.flush() }; runCatching { local?.release() }
        if (generation == token) {
          track = null; active = false; watch?.cancel(); watch = null
          focus?.let { am.abandonAudioFocusRequest(it) }; focus = null; job = null
        }
      }
    }
  }

  /** Synchronous pause/flush before cancellation: recording/background never waits for a coroutine. */
  fun stop() {
    generation++; active = false
    runCatching { track?.pause(); track?.flush() }; track = null
    watch?.cancel(); watch = null; job?.cancel(); job = null
    focus?.let { manager?.abandonAudioFocusRequest(it) }; focus = null
  }
}
