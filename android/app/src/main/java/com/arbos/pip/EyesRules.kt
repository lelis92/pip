package com.arbos.pip

import org.json.JSONArray
import org.json.JSONObject

/**
 * Just Pip's eyes, the part that needs no phone, so it can be tried on a computer: what kind of thing was sent, the
 * phone's note that goes with a picture or a file, what the chat keeps afterwards instead of it, and the check on
 * careful answers. The words live in assets/eyes.json, shared with brain/client/pip_eyes.py, so the evaluation sends
 * exactly what the app sends.
 *
 * A picture goes to the AI company only inside the message that carries it. Afterwards, on the phone and in every
 * later request, it is replaced by one short note: what they sent, and what Pip noted from it (the reply's <seen>
 * line, which is never shown). That is what lets a follow-up question about it work without sending it again.
 */
class EyesRules(json: String) {
  enum class Kind { PHOTO, PDF, TEXT, OTHER }
  private val o = JSONObject(json)
  val photo: JSONObject = o.getJSONObject("photo"); val page: JSONObject = o.getJSONObject("page"); val limits: JSONObject = o.getJSONObject("limits")
  private fun rx(p: String) = Regex(p.removePrefix("(?iu)"), RegexOption.IGNORE_CASE)
  private val riskyRx = rx(o.getString("risky")); private val safeRx = rx(o.getString("safe_claim"))
  private val withPictureT = o.getString("with_picture"); private val withTextT = o.getString("with_text")

  fun kind(mime: String?, name: String): Kind { val m = mime.orEmpty().lowercase(); val ext = name.substringAfterLast('.', "").lowercase()
    return when {
      m.startsWith("image/") -> Kind.PHOTO
      m == "application/pdf" || ext == "pdf" -> Kind.PDF
      m == "text/plain" || m == "text/markdown" || m == "text/csv" || ext in setOf("txt", "md", "csv", "text") -> Kind.TEXT
      else -> Kind.OTHER } }

  /** How the phone names what was sent. A photo's file name is left out: it says nothing and could say too much. */
  fun what(kind: Kind, pictures: Int, name: String): String { val w = o.getJSONObject("what")
    val key = when (kind) { Kind.PHOTO -> if (pictures > 1) "photos" else "photo"; Kind.PDF -> if (pictures > 1) "pages" else if (pictures == 1) "page" else "pdf"; else -> "text" }
    return w.getString(key).replace("{n}", "$pictures").replace("{name}", Fence.clean(name).replace("\"", "'").take(80)) }
  fun withPicture(what: String) = withPictureT.replace("{what}", what)
  fun withText(what: String) = withTextT.replace("{what}", what)

  /** A reply's shown words and its <seen> line, apart. A line cut off before its end is hidden all the same. */
  fun split(reply: String): Pair<String, String?> {
    val m = SEEN.find(reply) ?: return reply.trim() to null
    return reply.replace(SEEN, "").replace(Regex("\\n{3,}"), "\n\n").trim() to m.groupValues[1].trim().ifEmpty { null } }

  /**
   * After a turn, and for every copy written to disk: picture data, the phone's note and a file's words leave the
   * person's message, and one kept note takes their place. [seen] belongs to the newest such message (null: nothing
   * noted, as in a checkpoint taken mid-turn). <seen> lines leave the replies. Settled messages stay as they are.
   */
  fun settle(messages: JSONArray, seen: String?): JSONArray {
    val out = JSONArray(messages.toString()); val last = (out.length() - 1 downTo 0).firstOrNull { holds(out.getJSONObject(it)) }
    for (i in 0 until out.length()) { val m = out.getJSONObject(i); val c = m.getJSONArray("content")
      if (m.getString("role") == "assistant") { for (j in 0 until c.length()) c.getJSONObject(j).takeIf { it.optString("type") == "text" }?.let { it.put("text", split(it.getString("text")).first) }; continue }
      if (!holds(m)) continue
      val what = parts(c).map { it.optString("text") }.firstNotNullOfOrNull(::whatOf) ?: "something"
      val keep = parts(c).filterNot { it.optString("type") == "image" || noted(it.optString("text")) }
      val note = (if (i == last) seen else null)?.let { o.getString("kept").replace("{what}", what).replace("{seen}", Fence.clean(it).replace("<", "‹").replace(">", "›").take(900)) } ?: o.getString("kept_unseen").replace("{what}", what)
      m.put("content", JSONArray(keep + JSONObject().put("type", "text").put("text", note))) }
    return out }
  private fun parts(c: JSONArray) = List(c.length()) { c.getJSONObject(it) }
  private fun holds(m: JSONObject) = m.getString("role") == "user" && parts(m.getJSONArray("content")).any { it.optString("type") == "image" || noted(it.optString("text")) }
  /** The phone's own note about a picture or file, or a file's fenced words. */
  private fun noted(t: String) = t.startsWith(prefix(withPictureT)) || t.startsWith(prefix(withTextT)) || t.startsWith("[$FILE")
  private fun prefix(template: String) = template.substringBefore("{what}")
  private fun whatOf(t: String): String? = listOf(withPictureT, withTextT).firstNotNullOfOrNull { tpl -> if (t.startsWith(prefix(tpl))) t.removePrefix(prefix(tpl)).substringBefore(tpl.substringAfter("{what}").take(10)) else null }

  /** The request's size without picture data: the words around pictures keep the service's ordinary limit. */
  fun wordBytes(body: JSONObject): Int { val copy = JSONObject(body.toString()); val ms = copy.optJSONArray("messages") ?: JSONArray()
    for (i in 0 until ms.length()) ms.getJSONObject(i).optJSONArray("content")?.let { c -> for (j in 0 until c.length()) c.getJSONObject(j).takeIf { it.optString("type") == "image" }?.put("data", "") }
    return copy.toString().toByteArray().size }

  /** A file's words up to the limit, cut between words, and about how many pages were read (0: all of it). */
  fun cut(text: String): Pair<String, Int> { val max = limits.getInt("chars"); if (text.length <= max) return text to 0
    val end = text.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
    val c = text.substring(0, end).trimEnd(); return c to maxOf(1, Math.round(c.length / 2700.0).toInt()) }

  /** A text file's words. One that isn't UTF-8 is read as Central European (Windows-1250), as older Slovak files are. */
  fun decode(b: ByteArray): String = try { java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString() }
    catch (_: java.nio.charset.CharacterCodingException) { String(b, charset("windows-1250")) }.removePrefix("\uFEFF")

  /** Pip's own words about a file, in English or Slovak; any other language gets English. */
  fun said(lang: String, key: String, vararg fill: Pair<String, String>): String { val s = o.getJSONObject("said"); var t = (s.optJSONObject(lang) ?: s.getJSONObject("en")).getString(key)
    for ((k, v) in fill) t = t.replace("{$k}", v); return t }

  /** Whether a question about a picture touches eating, touching or giving something: it thinks on the careful tier. */
  fun risky(text: String) = riskyRx.containsMatchIn(text)
  /** Whether a reply sounds as if the picture showed something to be safe. The model gets one chance to put it right. */
  fun safeClaim(text: String) = safeRx.containsMatchIn(text)
  fun recheck(langName: String) = o.getString("recheck_safe").replace("{lang}", langName)

  companion object {
    /** How a file's fenced words begin, so the chat can take them out again. */
    const val FILE = "The file they sent"
    private val SEEN = Regex("<seen>([\\s\\S]*?)(?:</seen>|$)")
  }
}

/** JPEG on the computer side: pictures get smaller keeping their shape, and leave the phone without metadata. */
object Jpeg {
  /** The size for a picture whose long side may be at most [long]; never bigger than it was. */
  fun fit(w: Int, h: Int, long: Int): Pair<Int, Int> { val m = maxOf(w, h); if (m <= long) return w to h; val k = long.toDouble() / m
    return maxOf(1, Math.round(w * k).toInt()) to maxOf(1, Math.round(h * k).toInt()) }

  private class Seg(val marker: Int, val start: Int, val end: Int)
  /** The segments before the picture data begins; the rest of the file follows the last one. Throws if it isn't a JPEG. */
  private fun segments(b: ByteArray): Pair<List<Seg>, Int> {
    require(b.size > 4 && (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xFF) == 0xD8) { "not a jpeg" }
    val out = mutableListOf<Seg>(); var i = 2
    while (i + 4 <= b.size) {
      require((b[i].toInt() and 0xFF) == 0xFF) { "broken jpeg" }
      val marker = b[i + 1].toInt() and 0xFF
      if (marker == 0xFF) { i++; continue } // fill byte
      if (marker == 0xD9 || marker in 0xD0..0xD7 || marker == 0x01) { out += Seg(marker, i, i + 2); i += 2; continue }
      val len = ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF); require(len >= 2 && i + 2 + len <= b.size) { "broken jpeg" }
      out += Seg(marker, i, i + 2 + len); i += 2 + len
      if (marker == 0xDA) return out to i // start of scan: everything after is picture
    }
    error("broken jpeg") }
  /** APP1 to APP15 (Exif with its GPS position, XMP, ICC and makers' notes), comments, and a JFIF thumbnail. */
  private fun extra(b: ByteArray, s: Seg) = s.marker in 0xE1..0xEF || s.marker == 0xFE || (s.marker == 0xE0 && !(s.end - s.start >= 18 && String(b, s.start + 4, 5, Charsets.ISO_8859_1) == "JFIF\u0000" && b[s.start + 16].toInt() == 0 && b[s.start + 17].toInt() == 0))
  fun metadata(b: ByteArray): Boolean = segments(b).first.any { extra(b, it) }
  /** The same picture without any metadata segment. */
  fun clean(b: ByteArray): ByteArray { val (segs, scan) = segments(b); if (segs.none { extra(b, it) }) return b
    val out = java.io.ByteArrayOutputStream(b.size); out.write(b, 0, 2)
    for (s in segs) if (!extra(b, s)) out.write(b, s.start, s.end - s.start)
    out.write(b, scan, b.size - scan); return out.toByteArray() }
}
