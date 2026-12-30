package com.arbos.pip

import kotlin.math.*

/** The living mood as plain numbers, so it can be tested without a phone.
 *  The temperament someone picked is his home; joy, play, wonder and tenderness wander around it and find their way back.
 *  The temperament never overrules the mood: it only tints how each mood shows. Being hurt is Feelings.kt.
 *  Rules: being left alone never makes him feel worse, nothing here asks for attention, and only these numbers and one named
 *  kind of day are ever kept, never what was said. */
object Inner {
  data class Vec(val joy: Float = 0f, val play: Float = 0f, val wonder: Float = 0f, val tender: Float = 0f) {
    operator fun plus(o: Vec) = Vec(joy + o.joy, play + o.play, wonder + o.wonder, tender + o.tender)
    operator fun minus(o: Vec) = Vec(joy - o.joy, play - o.play, wonder - o.wonder, tender - o.tender)
    operator fun times(k: Float) = Vec(joy * k, play * k, wonder * k, tender * k) }

  /** The kinds of day the agent may tell him about. Nothing else is accepted, and nothing about why. */
  val DAYS = listOf("good news", "big day", "celebrating", "hard day", "tired")

  /** Where each temperament sits when nothing is going on. Natural ("pip") is worked out from the day, as before. */
  fun home(temper: String): Vec = when (temper) {
    "sunny" -> Vec(.62f, .15f, .10f); "calm" -> Vec(.28f, -.25f, 0f, .05f); "cheeky" -> Vec(.30f, .50f, .05f)
    "dry" -> Vec(.12f, .10f, -.15f); "curious" -> Vec(.25f, .05f, .50f); else -> Vec(.22f) }
  /** The moods of being hurt by someone: they come only from what was said to him (Feelings.kt), never from the numbers. */
  val SORE = setOf("cross", "hurt")

  /** What a kind of day does to his home, at full strength. Hard and tired days make him gentler, never gloomier. */
  fun bias(day: String): Vec = when (day) {
    "good news" -> Vec(joy = .35f, wonder = .10f); "celebrating" -> Vec(joy = .45f, play = .35f); "big day" -> Vec(joy = .10f, wonder = .20f, tender = .15f)
    "hard day" -> Vec(play = -.30f, tender = .60f); "tired" -> Vec(play = -.20f, tender = .25f); else -> Vec() }
  /** Tired days also lower his energy, so he moves less. */
  fun weary(day: String) = if (day == "tired") -.35f else if (day == "hard day") -.15f else 0f

  /** When a kind of day stops counting. A big day lasts until midnight, the rest for some hours. */
  fun until(day: String, nowMs: Long, hour: Float): Long { val h = 3_600_000L
    return nowMs + when (day) { "good news" -> 8 * h; "celebrating" -> 10 * h; "hard day" -> 14 * h; "tired" -> 10 * h; "big day" -> max(4f, 24f - hour).times(h).toLong(); else -> 0L } }
  /** How strongly a kind of day still counts: fully, then fading out over its last hour. */
  fun strength(nowMs: Long, untilMs: Long) = ((untilMs - nowMs) / 3_600_000f).coerceIn(0f, 1f)

  /** After something sad or serious he is soft at once, stays so for twenty minutes, then slowly lets go. */
  fun soft(nowMs: Long, softAt: Long): Float { if (softAt <= 0L || nowMs < softAt) return 0f; val m = (nowMs - softAt) / 60_000f; return if (m < 20) 1f else exp(-(m - 20) / 30f) }

  /** One number finding its way home. A sour moment passes quickly, a good one lingers. */
  fun pull(x: Float, home: Float, minutes: Float, upTau: Float, downTau: Float) = home + (x - home) * exp(-minutes / if (x < home) upTau else downTau)
  fun drift(s: Vec, home: Vec, minutes: Float) = Vec(pull(s.joy, home.joy, minutes, 14f, 70f), pull(s.play, home.play, minutes, 35f, 35f), pull(s.wonder, home.wonder, minutes, 50f, 50f), pull(s.tender, home.tender, minutes, 40f, 40f))
  fun clamp(s: Vec) = Vec(s.joy.coerceIn(-.6f, 1f), s.play.coerceIn(-.5f, 1f), s.wonder.coerceIn(-.5f, 1f), s.tender.coerceIn(0f, 1f))

  /** What a feeling in a reply does to him. Sadness makes him tender; annoyance is never taken up. */
  fun toned(tone: String): Vec = when (tone) {
    "happy", "excited", "proud" -> Vec(joy = .10f); "tender" -> Vec(joy = .05f, tender = .15f); "amused", "sly" -> Vec(joy = .06f, play = .16f)
    "curious", "surprised" -> Vec(wonder = .20f); "shy" -> Vec(tender = .05f); "sad", "concerned" -> Vec(play = -.30f, tender = .35f); else -> Vec() }
  fun sad(tone: String) = tone == "sad" || tone == "concerned"

  /** The mood that shows now, from the numbers, the hour's energy, how soft he is and how sore ([sore]: "cross", "hurt" or ""). */
  fun pick(temper: String, s: Vec, home: Vec, energy: Float, soft: Float, sore: String = ""): String {
    if (soft > .5f) return "tender"
    if (sore in SORE) return sore
    if (s.tender > .45f) return "tender"
    if (temper == "pip") return when { s.joy < -.12f -> "grumpy"; energy < -.45f -> "calm"; s.joy > .52f && energy > -.1f -> "sunny"; s.play > .34f -> "cheeky"; s.wonder > .32f -> "curious"; energy < -.15f -> "calm"; else -> "pip" }
    val d = s - home
    return when { d.joy < -.32f -> "grumpy"; d.joy > .30f && temper != "sunny" -> "sunny"; d.play > .30f && temper != "cheeky" -> "cheeky"; d.wonder > .30f && temper != "curious" -> "curious"; energy < -.5f && temper != "calm" -> "calm"; else -> temper }
  }
  /** How much a passing mood shows in the face over the temperament's tint: mostly, and softness and hurt nearly take over. */
  fun weight(temper: String, now: String) = when { now == "tender" -> .8f; now in SORE -> .75f; now == temper || now == "pip" -> 0f; else -> .65f }
  /** The mood his touch reactions, roaming and voice follow: the passing mood if there is one, else the temperament. */
  fun lean(temper: String, now: String) = if (now == "pip" || now == temper) temper else now

  /** The mood sent with each message, so the words can match the face. Nothing when it would only repeat the temperament. */
  fun told(temper: String, now: String, soft: Float, own: Boolean) = when { !own -> ""; soft > .5f || now == "tender" -> "tender"; now == temper -> ""; else -> now }

  /** Softness on any face: lids a little lower, a gentle smile, and the eyes keep still. */
  fun tender(p: Pose) = p.copy(lid = max(p.lid, .22f), slope = -.12f, curve = min(max(p.curve, .9f), 1.5f), mw = p.mw.coerceIn(2.8f, 3.8f), lx = p.lx * .45f, x = p.x * .4f, joy = 0f, brow = 0f, tilt = p.tilt * .5f + .05f, mx = 0f)
}
