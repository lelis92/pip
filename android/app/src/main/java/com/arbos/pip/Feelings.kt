package com.arbos.pip

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Being hurt when someone is mean to him, and coming round. The model only names what a message did between them
 * (assets/feelings.json "words"); this code decides how long it lasts and what eases it. No Android here, so it is tested
 * as it is. Nothing ever comes of absence, silence or doing little, and no button sets it. FEELINGS.md says why.
 */
class Feelings(json: String) {
  private val o = JSONObject(json)
  private val hurt = o.getJSONObject("hurt")
  private val minute = 60_000L
  val tempers: List<String> = o.getJSONArray("tempers").let { a -> List(a.length()) { a.getString(it) } }
  val words: List<String> = o.getJSONArray("words").let { a -> List(a.length()) { a.getString(it) } }
  /** Every word that may follow the feeling: the kinds of day, then what happened between them. */
  val known get() = Inner.DAYS + words
  private val renamed = o.getJSONObject("renamed")
  val between: String = o.getString("between")
  /** How to carry being cross or hurt ("cross", "hurt"), in the temperament's own way of sulking. */
  fun sore(mood: String, temper: String): String = o.getJSONObject("sore").optString(mood).replace("{huff}", o.getJSONObject("huff").optString(temper(temper), o.getJSONObject("huff").getString("pip")))

  /** A temperament as it is saved now: an old choice that is no longer offered moves to its nearest (Grumpy to Dry). */
  fun temper(k: String?): String = when { k == null -> "pip"; k in tempers -> k; renamed.has(k) -> renamed.getString(k); else -> "pip" }

  /** When it last hurt, when it starts to ease, when it is over, and how many cheek rubs have counted. */
  data class Sore(val at: Long = 0, val fade: Long = 0, val end: Long = 0, val eased: Int = 0) {
    fun encode() = "$at $fade $end $eased"
    companion object { fun decode(s: String?): Sore = s?.split(" ")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 4 }?.let { Sore(it[0], it[1], it[2], it[3].toInt()) } ?: Sore() }
  }
  class Eased(val sore: Sore, val madeUp: Boolean)

  /** How sore he is, from 1 (just hurt) to 0 (all over). A clock moved back counts as just hurt; [normal] takes care of far. */
  fun strength(s: Sore, now: Long): Float { if (s.end <= 0) return 0f; val t = max(now, s.at); if (t >= s.end) return 0f; if (t < s.fade) return 1f
    return ((s.end - t).toFloat() / max(1L, s.end - s.fade)).coerceIn(0f, 1f) }
  /** The mood it shows as: cross while strong, then coming round ("hurt"), then nothing. */
  fun mood(s: Sore, now: Long) = strength(s, now).let { if (it <= 0f) "" else if (it > hurt.getDouble("cross_above")) "cross" else "hurt" }
  /** Just hurt: a sad face in the reply to it belongs to the hurt, and is no reason to go soft. */
  fun fresh(s: Sore, now: Long) = s.at > 0 && now - s.at in 0..hurt.getLong("fresh_seconds") * 1000
  /** A sore that a clock moved far back would stretch is simply over: when unsure, he forgives. */
  fun normal(s: Sore, now: Long) = if (s.end - now > max_() + 10 * minute) Sore() else s
  private fun max_() = hurt.getLong("max_minutes") * minute

  /** Someone was unkind ("unkind") or truly nasty ("cruel") to him. Unkind again while he is still sore counts as cruel. */
  fun hurt(s: Sore, word: String, now: Long, temper: String): Sore {
    val kind = if (word == "cruel" || strength(s, now) > 0f) "cruel" else "unkind"; val w = hurt.getJSONObject(kind)
    val k = hurt.getJSONObject("temper").optDouble(temper(temper), 1.0)
    val hold = (w.getLong("hold_minutes") * minute * k).toLong(); val fade = (w.getLong("fade_minutes") * minute * k).toLong()
    val end = min(max(s.end, now + hold + fade), now + max_())
    return Sore(now, min(max(s.fade, now + hold), end), end, if (strength(s, now) > 0f) s.eased else 0) }

  /** A sincere sorry ends it at once (the glad moment); a grudging one halves what is left; kindness and a rub take a little off. */
  fun ease(s: Sore, word: String, now: Long): Eased { if (strength(s, now) <= 0f) return Eased(s, false)
    val left = s.end - now
    return when (word) {
      "sorry" -> Eased(Sore(), true)
      "half sorry" -> { val end = now + (left * hurt.getDouble("half_sorry")).toLong(); Eased(s.copy(fade = now - (end - now), end = end), false) }
      "kind" -> { val k = hurt.getDouble("kind"); Eased(s.copy(fade = now + (max(0L, s.fade - now) * k).toLong(), end = now + (left * k).toLong()), false) }
      "touch" -> if (s.eased >= hurt.getInt("touches")) Eased(s, false) else { val k = hurt.getDouble("touch"); Eased(s.copy(fade = now + (max(0L, s.fade - now) * k).toLong(), end = now + (left * k).toLong(), eased = s.eased + 1), false) }
      else -> Eased(s, false) } }

  private val tag = Regex("^\\s*\\[\\[\\s*[a-z]{3,14}\\s*((?:[,;|/]\\s*[a-z][a-z -]{0,30}?\\s*){1,2})\\]\\]", RegexOption.IGNORE_CASE)
  /** The known words after the feeling of a reply, such as [[sad, unkind]] or [[tender, hard day]]; anything else is ignored. */
  fun marks(said: String): List<String> = tag.find(said)?.groupValues?.get(1)?.split(',', ';', '|', '/')?.map { it.trim().lowercase().replace('-', ' ').split(Regex("\\s+")).joinToString(" ") }?.filter { it in known } ?: emptyList()

}
