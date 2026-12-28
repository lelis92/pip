package com.arbos.pip

import androidx.compose.runtime.*
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What Just Pip enforces in code around the model, rather than asking it nicely: which language to answer in, which
 * topics get the careful (hard) thinking, when a reply claims something the phone did not do, and the phone's own note
 * at the end of each message. The patterns live in assets/mind.json, shared with brain/client/pip_client.py, so the
 * evaluation measures exactly these rules.
 */
class Rules(json: String) {
  private val o = JSONObject(json)
  private val langs = o.getJSONObject("languages")
  // Android's ICU-based Pattern is pickier about inline flags than desktop Java, so "(?iu)" becomes an option instead.
  private fun rx(p: String) = Regex(p.removePrefix("(?iu)"), RegexOption.IGNORE_CASE)
  private val claimRx = o.getJSONObject("claims").let { c -> c.keys().asSequence().associateWith { rx(c.getString(it)) } }
  private val carefulRx = rx(o.getString("careful"))
  private val detailRx = rx(o.getString("detail"))
  private val sadRx = o.optString("sad").takeIf { it.isNotEmpty() }?.let(::rx)
  val fallbackLanguage: String = o.getString("default_language")
  /** The phone's result when the person chose Not now: singular and plain, so a Slovak answer stays with ty, not vy. */
  val declined: String = o.optString("declined").ifEmpty { "They chose Not now on the card, so nothing happened." }

  /** The language of a message by marker words and letters; [previous] when it can't tell ("ok", a smile). */
  fun language(text: String, previous: String?): String {
    val scores = scores(text)
    val sorted = scores.values.sortedDescending()
    val best = scores.maxBy { it.value }
    return if (best.value < 1 || sorted.size > 1 && sorted[0] == sorted[1]) previous ?: fallbackLanguage else best.key
  }
  private val ackWords = o.getJSONArray("ack_words").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
  private fun words(text: String) = Regex("\\p{L}+(?:'\\p{L}+)?").findAll(text.lowercase()).map { it.value }.toList()
  /** Careful topics get the hard tier, and so does the message after one: "She weighs 16 kilos" follows a medicine question. */
  private fun scores(text: String): Map<String, Double> {
    val w = words(text)
    return langs.keys().asSequence().associateWith { code ->
      val l = langs.getJSONObject(code); val known = l.getJSONArray("words").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
      w.count { it in known } + text.lowercase().count { it in l.getString("letters") } / 2.0
    }
  }
  /** A reply clearly in another language: at least two marks of it and twice as many as of the asked one. */
  fun offLanguage(text: String, lang: String): Boolean { val s = scores(text); val other = s.filterKeys { it != lang }.values.maxOrNull() ?: 0.0; return other >= 2 && other >= 2 * (s[lang] ?: 0.0) }
  fun careful(text: String, previous: String = "") = carefulRx.containsMatchIn(text) || carefulRx.containsMatchIn(previous)
  /** Only thanks or agreement: no question, a few words, a thank-you or okay word. */
  fun ack(text: String) = '?' !in text && words(text).let { w -> w.size in 1..12 && w.any { it in ackWords } }
  fun detail(text: String) = detailRx.containsMatchIn(text)
  /** Which kinds of finished action ("remind", "remember", "send") a reply says happened. */
  fun claims(text: String): Set<String> = claimRx.filterValues { it.containsMatchIn(text) }.keys
  /**
   * What the person sees after a round: the words that followed the phone's results. Words written alongside a tool call are
   * shown only if every tool worked; otherwise the phone says plainly that nothing changed.
   */
  fun shown(final: String, held: List<String>, allOk: Boolean, lang: String) = final.ifBlank { if (held.isNotEmpty() && allOk) held.joinToString(" ") else fallback(lang, "failed") }
  /** Claims in [text] that the phone's successful actions this turn ([happened]: tool names, "phone:time" for alarms, timers and calendar) don't back. */
  fun wrongClaims(text: String, happened: Set<String>) = claims(text).filterNot { kind -> when (kind) { "remind" -> "remind" in happened || "phone:time" in happened || "watch" in happened || "morning" in happened; "remember" -> "remember" in happened; else -> "phone" in happened } }.toSet()
  fun name(lang: String): String = langs.optJSONObject(lang)?.getString("name") ?: "English"
  fun fallback(lang: String, kind: String): String = (o.getJSONObject("fallback").optJSONObject(lang) ?: o.getJSONObject("fallback").getJSONObject("en")).getString(kind)
  fun recheck(kinds: Collection<String>, lang: String = "en") = kinds.sorted().joinToString(" ") { o.getJSONObject("recheck").getString(it).replace("{lang}", name(lang)) }
  /** Grief, worry, loneliness or a plea for company: very few words, no advice and no questions. Never on a careful
   *  topic: "I'm scared, he swallowed a battery" needs the one thing to do, not company. */
  fun sad(text: String) = sadRx?.containsMatchIn(text) == true && !careful(text)
  /** How to answer this message: "detail" when they asked for it, "ack" for thanks, "sad" for a sad moment, else "short". */
  fun how(text: String) = if (detail(text)) "detail" else if (ack(text)) "ack" else if (sad(text)) "sad" else "short"
  /** The phone's note at the end of a message: the time and how to answer. Never shown; the model is told not to mention it. */
  fun phoneBlock(now: ZonedDateTime, lang: String, how: String = "short"): String {
    val words = o.getJSONObject("brief").getString(how).replace("{lang}", name(lang))
    return "<phone>Now ${now.format(STAMP)}, ${now.zone.id} (${now.offset.id.let { if (it == "Z") "+00:00" else it }}). $words</phone>"
  }
  /** The first language before anyone has said anything: the phone's own, if we know it. */
  fun startLanguage(locale: Locale = Locale.getDefault()) = if (langs.has(locale.language)) locale.language else fallbackLanguage

  companion object {
    private val STAMP = DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.ENGLISH)
    val shared by lazy { Rules(Store.app.assets.open("mind.json").bufferedReader().use { it.readText() }) }
  }
}

/** Invitation codes for Just Pip. Never logged; held only in memory until the account exists. */
object Invite {
  /** What is in the code field. Filled by a pip://join/ link; cleared once the account exists. Never logged or saved. */
  var pending by mutableStateOf("")
  /** The code in the field came with a pip://join/ link and hasn't been edited. */
  var linked by mutableStateOf(false)
  private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
  /** Same reading as the service: a pip://join/ link or the code, any case, spaces and dashes ignored, O as 0, I and L as 1. */
  fun normal(raw: String): String? {
    if (raw.length > 200) return null
    val s = raw.trim().replace(Regex("^pip://join/", RegexOption.IGNORE_CASE), "").uppercase().replace(Regex("[\\s-]"), "").replace('O', '0').replace('I', '1').replace('L', '1')
    return if (s.length == 12 && s.all { it in ALPHABET }) s else null
  }
  private val WHOLE = Regex("(?<![0-9A-Z])[0-9A-Z]{4}[ -][0-9A-Z]{4}[ -][0-9A-Z]{4}(?![0-9A-Z])", RegexOption.IGNORE_CASE)
  /** What the boxes show while a code is typed or pasted. A whole message works too: the code is found inside it. */
  fun typed(raw: String): String { val t = raw.take(1000)
    return (WHOLE.find(t)?.value ?: t.trim().replace(Regex("^pip://join/", RegexOption.IGNORE_CASE), "")).uppercase()
      .replace('O', '0').replace('I', '1').replace('L', '1').filter { it in ALPHABET }.take(12) }
  fun pretty(code: String) = normal(code)?.chunked(4)?.joinToString("-") ?: code.trim()
  /** A code from an opened link, or null if the link is not an invitation. */
  fun fromLink(link: String): String? = if (link.startsWith("pip://join/", ignoreCase = true)) normal(link) else null
  /** An opened pip://join/ link. True if it was one, whatever it held. Leads to the Just Pip step of setting up, with the code filled in. */
  fun open(link: String): Boolean {
    if (!link.startsWith("pip://join/", ignoreCase = true)) return false
    if (!BuildConfig.OWN_MIND) { Brain.jot("That's an invitation for Just Pip, which this version of me doesn't have yet."); return true }
    if (Minds.isOwn && Store.ownAccount != null) { Brain.jot("We're already thinking together, so this code isn't needed. Keep it for someone else."); return true }
    pending = fromLink(link)?.let(::pretty) ?: link.substringAfter("join/").take(60); linked = true
    // In the first minute, the name and the face come first; the code waits in the Just Pip step, already filled in.
    if (!Welcome.active) { Welcome.route("privacy"); Welcome.go(3) } else if (Welcome.step >= 3) Welcome.route("privacy")
    return true
  }
  /** Pip's words for why setting up didn't work. [offline] is a failure to reach the service at all. */
  fun said(reason: String?, offline: Boolean): String = when {
    offline -> "I can't reach the internet just now. Check your Wi-Fi or data, then try again."
    reason == "invite_invalid" -> "Hm, that code doesn't open my door. It may be used up or too old. Ask the person who sent it for a fresh one."
    reason == "invite_required" -> "Just Pip is by invitation for now. When someone sends you a code, put it in here."
    reason == "try_later" -> "That's a lot of tries. Let's rest a little and try again in an hour."
    reason == "trial_unavailable" -> "Free days aren't available on this connection right now. You can connect your own agent, or try later."
    reason == "limit_reached" || reason == "global_limit" -> "All the thinking for today is used up. Please try again tomorrow."
    reason == "busy" -> "Lots going on at my end. Try again in a minute."
    else -> "My thinking place isn't answering just now. It isn't you. Please try again a bit later."
  }
}
