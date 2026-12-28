package com.arbos.pip

import java.text.Normalizer
import java.util.Locale
import kotlin.math.*

data class SingGate(val front: Boolean = true, val sounds: Boolean = true,
  val recording: Boolean = false, val faceDown: Boolean = false, val covered: Boolean = false,
  val question: Boolean = false, val busy: Boolean = false, val voicePlaying: Boolean = false) {
  val allowed get() = front && sounds && !recording && !faceDown && !covered && !question && !busy && !voicePlaying
}

enum class SingStyle(val label: String) { YODEL("Yodel"), OPERA("Opera"), SCAT("Scat"), LULLABY("Lullaby") }
sealed interface SingCommand {
  data class Start(val style: SingStyle) : SingCommand
  data object Stop : SingCommand
  data object Replay : SingCommand
}

/** Deliberately bounded request grammar, not a keyword detector. Unknown titles go to the agent. */
object SingIntent {
  fun parse(raw: String, inSinging: Boolean = false): SingCommand? {
    if (raw.length > 180 || raw.any { it in "\n\"“”`" }) return null
    var t = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
      .replace(Regex("\\p{M}+"), "").trim().trimEnd('.', '!', '?').trim()
    t = t.replace(Regex("^pip[, ]+"), "").replace(Regex("\\s+"), " ")
    t = t.removePrefix("please ").removePrefix("prosim ").replace(Regex(",? (?:please|prosim)$"), "")
    if (t in listOf("stop singing", "stop yodeling", "stop yodelling", "prestan spievat", "prestan jodlovat")) return SingCommand.Stop
    if (inSinging && t in listOf("stop", "enough", "staci", "ticho")) return SingCommand.Stop
    if (inSinging && t in listOf("again", "sing again", "replay", "este raz", "znovu", "zaspievaj znova")) return SingCommand.Replay
    t = t.removePrefix("can you ").removePrefix("could you ").removePrefix("would you ")
      .removePrefix("mozes ").removePrefix("mohol by si ")
    if (t in listOf("yodel", "yodel for me", "jodluj", "jodluj mi", "zajodluj", "zajodluj mi", "jodlovat", "mi zajodlovat")) return SingCommand.Start(SingStyle.YODEL)
    t = t.removeSuffix(" for me").removeSuffix(" in your own voice").removeSuffix(" svojimi zvukmi")
    val en = Regex("sing(?: me)?(?: (?:a|an|some|little|short)\\b)? ?(.*)").matchEntire(t)
    val sk = Regex("(?:zaspievaj|spievaj|zaspievat|spievat)(?: mi)? ?(.*)").matchEntire(t)
      ?: Regex("mi (?:zaspievat|spievat) ?(.*)").matchEntire(t)
    val name = (en ?: sk)?.groupValues?.get(1) ?: return null
    val style = when (name) {
      "", "something", "song", "little song", "short song", "nieco", "piesen", "pesnicku" -> SingStyle.YODEL
      "yodel", "yodeling", "yodelling", "jodel", "jodlovanie" -> SingStyle.YODEL
      "opera", "operu", "operne", "like an opera singer" -> SingStyle.OPERA
      "scat", "scat singing", "skat" -> SingStyle.SCAT
      "lullaby", "uspavanku", "uspavanka" -> SingStyle.LULLABY
      else -> return null
    }
    return SingCommand.Start(style)
  }
}

/** An original miniature, not a quotation or a request for a known song. Times are seconds. */
data class SingNote(val at: Double, val length: Double, val midi: Int, val vowel: Int, val gain: Double, val high: Boolean)
data class SingFrame(val energy: Float = 0f, val pitch: Float = 0f, val round: Float = 0f, val breath: Boolean = false)
data class SingScore(val style: SingStyle, val variation: Int, val notes: List<SingNote>, val duration: Double) {
  fun frame(seconds: Double): SingFrame {
    val n = notes.lastOrNull { seconds >= it.at && seconds < it.at + it.length } ?: return SingFrame(breath = seconds in .12..(duration - .4))
    val age = seconds - n.at
    return SingFrame(SingSynth.envelope(age, n.length, style).toFloat(), (n.midi - 69) / 12f,
      if (n.vowel == 3 || n.vowel == 4) 1f else .25f, false)
  }
  companion object {
    const val VARIATIONS = 3
    fun make(style: SingStyle, variation: Int): SingScore {
      val v = Math.floorMod(variation, VARIATIONS)
      // Each row is a separately written phrase; high notes in yodel flip to a hollow head register.
      val pitches = when (style) {
        SingStyle.YODEL -> arrayOf(
          intArrayOf(65,77,69,81,67,79,72,81,69,77,67,65),
          intArrayOf(67,79,72,84,69,81,67,79,74,81,72,67),
          intArrayOf(69,81,65,77,72,84,69,81,67,79,72,69))[v]
        SingStyle.OPERA -> arrayOf(
          intArrayOf(65,69,72,70,77,74,69,72,65),
          intArrayOf(67,72,70,74,79,77,72,69,67),
          intArrayOf(64,71,68,73,76,80,73,71,64))[v]
        SingStyle.SCAT -> arrayOf(
          intArrayOf(65,72,68,75,70,68,72,77,74,68,70,65,72,65),
          intArrayOf(67,74,70,72,77,73,70,79,75,72,70,74,69,67),
          intArrayOf(69,76,72,79,74,77,72,81,78,76,74,71,76,69))[v]
        SingStyle.LULLABY -> arrayOf(
          intArrayOf(65,72,69,67,70,69,64,65),
          intArrayOf(67,74,70,69,72,70,66,67),
          intArrayOf(64,71,68,66,69,68,63,64))[v]
      }
      var at = .38
      val notes = pitches.mapIndexed { i, p ->
        val last = i == pitches.lastIndex
        val length = when (style) {
          SingStyle.YODEL -> if (last) .65 else if (i % 4 == 3) .38 else .22
          SingStyle.OPERA -> if (last) 1.65 else if (i == 4) 1.45 else if (i % 3 == 0) .75 else .42
          SingStyle.SCAT -> if (last) .55 else if (i % 3 == 0) .30 else .13
          SingStyle.LULLABY -> if (last) 1.25 else if (i % 3 == 0) .95 else .65
        }
        val vowel = when (style) {
          SingStyle.YODEL -> if (p >= 77) 4 else 3
          SingStyle.OPERA -> if (i == 4 || last) 0 else (i + v) % 4
          SingStyle.SCAT -> (i * 3 + v) % 5
          SingStyle.LULLABY -> if (i % 3 == 0) 4 else 3
        }
        val n = SingNote(at, length, p, vowel,
          when (style) { SingStyle.LULLABY -> .26; SingStyle.OPERA -> if (i == 4) .49 else .42; else -> .40 },
          style == SingStyle.YODEL && p >= 77)
        at += length + when {
          last -> .0
          style == SingStyle.SCAT -> if (i % 4 == 3) .26 else if (i % 2 == 0) .065 else .12
          style == SingStyle.YODEL -> if (i % 4 == 3) .29 else .018
          style == SingStyle.OPERA -> if (i == 3 || i == 6) .32 else .065
          else -> .16
        }
        n
      }
      return SingScore(style, v, notes, at + .45)
    }
  }
}

/** Same rounded oscillator family as make_audio.py voice/bubble; no samples, speech engine or network. */
object SingSynth {
  const val RATE = 32000
  fun envelope(t: Double, length: Double, style: SingStyle): Double {
    if (t <= 0 || t >= length) return 0.0
    val attack = if (style == SingStyle.LULLABY) .065 else if (style == SingStyle.OPERA) .045 else .012
    val release = min(length * .28, if (style == SingStyle.LULLABY) .18 else .065)
    return sin(min(1.0, t / attack) * PI / 2).pow(2) * sin(min(1.0, (length - t) / release) * PI / 2).pow(2) * (1 - .16 * t / length)
  }
  fun render(score: SingScore): ShortArray {
    val mix = DoubleArray((score.duration * RATE).toInt())
    score.notes.forEachIndexed { index, note ->
      val start = (note.at * RATE).toInt(); val count = (note.length * RATE).toInt()
      var phase = 0.0
      for (i in 0 until count) {
        val t = i.toDouble() / RATE; val u = t / note.length
        val vibrato = when (score.style) { SingStyle.OPERA -> .58; SingStyle.LULLABY -> .10; SingStyle.SCAT -> .13; else -> .16 } * min(1.0, max(0.0, t - .13) / .30)
        val scoop = (if (note.high) -.15 else -.65) * exp(-t * 35) + .11 * sin(PI * u)
        val pitch = note.midi + scoop + vibrato * sin(2 * PI * (if (score.style == SingStyle.OPERA) 5.3 else 4.7) * t + index * .7)
        val f = 440 * 2.0.pow((pitch - 69) / 12)
        phase += 2 * PI * f / RATE
        // The familiar bubbly body stays dominant, even when he opens his vowels for opera.
        val second = if (note.high) .12 else when (note.vowel) { 0 -> .30; 1 -> .24; 2 -> .19; 3 -> .24; else -> .12 }
        val third = if (note.high) .025 else .16 * (1 - u) * (if (note.vowel == 4) .35 else 1.0)
        val body = sin(phase) + second * sin(2 * phase) + third * sin(3 * phase)
        val swell = if (score.style == SingStyle.OPERA) .67 + .33 * sin(PI * u).pow(2) else 1.0
        mix[start + i] += body * envelope(t, note.length, score.style) * note.gain * swell
      }
      // A tiny filtered electronic intake only at phrase breaks; rests stay rests.
      val previousEnd = if (index == 0) 0.0 else score.notes[index - 1].let { it.at + it.length }
      if (note.at - previousEnd > .22) {
        val from = ((note.at - .15) * RATE).toInt(); var seed = 3917 + index * 71 + score.variation; var low = 0.0
        repeat((.10 * RATE).toInt()) { j ->
          seed = seed * 1664525 + 1013904223
          val white = (seed ushr 8) / 8388608.0 - 1
          low += .24 * (white - low)
          mix[from + j] += low * .012 * sin(PI * j / (.10 * RATE)).pow(2)
        }
      }
    }
    return ShortArray(mix.size) { i -> (mix[i].coerceIn(-.62, .62) * 32767).roundToInt().toShort() }
  }
}
