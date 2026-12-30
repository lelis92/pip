package com.arbos.pip

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.*

/**
 * Showing Pip something. The idea in one sentence: what you show him becomes his own square lights while he looks
 * (a photo as a picture made of him), or he reads it over an open book (a page; Life.kt), and his face comes back with
 * the answer.
 * The picture is never sent again; these lights live only on this phone, for the length of one look.
 */
object Looking {
  /** The lights of what he is looking at, COLS by ROWS, 0 to 1; null when he isn't. */
  @Volatile var lights: FloatArray? = null; private set
  @Volatile var page = false; private set
  /** Too dark or too flat to make out: he squints, and his face says so after the answer. */
  @Volatile var dim = false; private set
  @Volatile private var answeredFlag = false
  private var startAt = -1f; private var endAt = -1f

  /** He starts looking at what they sent with these words. */
  suspend fun start(h: Held?) { val f = h?.file ?: return
    val kind = Eyes.rules.kind(h.mime, h.name)
    val l = withContext(Dispatchers.IO) { runCatching { Halftone.of(f, kind) }.getOrNull() } ?: return
    page = kind != EyesRules.Kind.PHOTO; dim = Halftone.flat(l)
    val lit = Halftone.inked(l, Colours.skin().let { it.ink.luminance() < it.paper.luminance() }); answeredFlag = false
    // a page or a text file: he reads it over the top of an open book, one line of it at a time (Life.kt); a photo
    // still becomes his lights
    if (page) { lights = null; Life.read(Halftone.lengths(lit)); return }
    lights = lit; startAt = -1f; endAt = -1f }
  /** The answer is here: the picture goes back into his face, or the book closes at once. */
  fun answered() { if (lights != null) answeredFlag = true; Life.answered() }
  /** Waits until the picture has gone back into his face: at most a few seconds, also when nothing is drawing him. */
  suspend fun away() { withTimeoutOrNull(4_500) { while (lights != null) kotlinx.coroutines.delay(50) } }
  fun stop() { if (lights != null) answeredFlag = true; Life.answered() }
  /** Whether the person's previous message had a picture or a file: a follow-up about it stays careful too. */
  fun recent(messages: org.json.JSONArray): Boolean { for (i in messages.length() - 1 downTo 0) { val m = messages.getJSONObject(i); if (m.getString("role") != "user") continue
    val c = m.getJSONArray("content"); if ((0 until c.length()).any { c.getJSONObject(it).optString("text").startsWith("<phone>Here they sent") }) return true
    if ((0 until c.length()).any { c.getJSONObject(it).optString("type") == "text" && !c.getJSONObject(it).optString("text").startsWith("<phone>") }) return false }
    return false }

  /**
   * One light of his face [f] at (i, j), as he looks at a photo. In: the picture rises through him light by light, in
   * his own dissolve. While looking: his gaze passes over it. Out: his face comes back the same way. Reduced motion:
   * the picture holds still.
   */
  fun blend(i: Int, j: Int, t: Float, f: Float, r: Float): Float {
    val p = lights ?: return f
    if (startAt < 0) startAt = t
    // he looks for at least a moment, so a quick answer never just flashes the picture
    if (answeredFlag && endAt < 0) endAt = max(t, startAt + 1.8f)
    val k = if (endAt >= 0 && t >= endAt) 1 - (t - endAt) / .75f else (t - startAt) / .9f
    if (endAt >= 0 && k <= -.5f) { lights = null; return f }
    val e = t - startAt; val calm = Brain.calm
    // reduced motion: no dissolve; the picture is simply there while he looks, and gone with the answer
    if (calm && endAt >= 0 && t >= endAt) { lights = null; return f }
    val m = if (calm) 1f else (k * 1.7f - r * .7f).coerceIn(0f, 1f); if (m <= 0f) return f
    var v = p[j * COLS + i]
    if (!calm) { val x = (e * 6.5f).mod(COLS + 12f) - 6f; val g = exp(-((i - x) / 2.2f).pow(2)); v = (v * (.78f + .22f * g) + .12f * g * v).coerceIn(0f, 1f) }
    if (dim && !calm) v *= .8f + .2f * sin(e * 2.1f)
    return f * (1 - m) + v * m }
}

/** Pictures as his lights, without a phone where possible: fitted, stretched, inked. */
object Halftone {
  const val W = COLS * 4; const val H = ROWS * 4; private const val DETAIL = 2f
  /** Luminance 0 to 1, COLS by ROWS, of a picture fitted inside his grid; -1 where the picture isn't. */
  fun cells(lum: FloatArray, w: Int, h: Int): FloatArray { val out = FloatArray(COLS * ROWS) { -1f }
    val k = min(COLS.toFloat() / w, ROWS.toFloat() / h); val cw = w * k; val ch = h * k; val x0 = (COLS - cw) / 2; val y0 = (ROWS - ch) / 2
    for (j in 0 until ROWS) for (i in 0 until COLS) { val ax = ((i - x0) / k).toInt(); val ay = ((j - y0) / k).toInt(); val bx = ((i + 1 - x0) / k).toInt(); val by = ((j + 1 - y0) / k).toInt()
      if (i + .5f < x0 || i + .5f > x0 + cw || j + .5f < y0 || j + .5f > y0 + ch) continue
      var s = 0f; var q = 0f; var n = 0; for (y in ay.coerceIn(0, h - 1)..(by - 1).coerceIn(0, h - 1)) for (x in ax.coerceIn(0, w - 1)..(bx - 1).coerceIn(0, w - 1)) { val l = lum[y * w + x]; s += l; q += l * l; n++ }
      // detail counts as ink: a line of small writing on white paper shows as a row of lights, not as blank paper
      val mean = if (n > 0) s / n else lum[(ay.coerceIn(0, h - 1)) * w + ax.coerceIn(0, w - 1)]; val sd = if (n > 1) sqrt(max(0f, q / n - mean * mean)) else 0f
      out[j * COLS + i] = max(0f, mean - DETAIL * sd) }
    return out }
  private fun inside(c: FloatArray) = c.filter { it >= 0 }.sorted()
  /** Too dark or too flat to make out much. */
  fun flat(c: FloatArray): Boolean { val s = inside(c); if (s.isEmpty()) return true; val lo = s[(s.size * .05).toInt()]; val hi = s[(s.size * .95).toInt().coerceAtMost(s.size - 1)]; return hi - lo < .12f || s.average() < .08 }
  /** As lights: stretched to the picture's own range, so a dim photo still shows what it can. The ink side lights up. */
  fun inked(c: FloatArray, inkDark: Boolean): FloatArray { val s = inside(c); if (s.isEmpty()) return FloatArray(c.size)
    val lo = s[(s.size * .02).toInt()]; val hi = s[(s.size * .98).toInt().coerceAtMost(s.size - 1)]; val span = max(.06f, hi - lo)
    return FloatArray(c.size) { if (c[it] < 0) 0f else { val n = ((c[it] - lo) / span).coerceIn(0f, 1f); val v = if (inkDark) 1 - n else n; if (v < .1f) 0f else v.pow(.9f) } } }
  /** The rows of a page that hold words, top to bottom. */
  fun rows(p: FloatArray) = (0 until ROWS).filter { j -> (0 until COLS).count { p[j * COLS + it] > .35f } >= 3 }
  /** How long each row with words is, from its first lit light to its last, as a share (0 to 1) of the longest one. */
  fun lengths(p: FloatArray): List<Float> { val r = rows(p).map { j -> val lit = (0 until COLS).filter { p[j * COLS + it] > .35f }; (lit.last() - lit.first() + 1).toFloat() }
    val most = r.maxOrNull() ?: return emptyList(); return r.map { it / most } }
  /** A text file as a page: each line its words' lengths in lights, a line of space between. Luminance, as a photo. */
  fun page(text: String): FloatArray { val lum = FloatArray(W * H) { 1f }; var y = 6
    for (line in text.lines().filter { it.isNotBlank() }.take(H / 8)) { var x = 8
      for (word in line.trim().split(Regex("\\s+"))) { val len = (word.length * 1.6f).toInt().coerceIn(2, W - 16); if (x + len > W - 8) { y += 8; x = 8; if (y > H - 8) break }
        for (yy in y until y + 4) for (xx in x until x + len) lum[yy * W + xx] = 0f; x += len + 3 }
      y += 8; if (y > H - 8) break }
    return cells(lum, W, H) }
  /** What a held file looks like as lights: a photo, the first page of a PDF, or a text file's lines. */
  fun of(f: File, kind: EyesRules.Kind): FloatArray? = when (kind) {
    EyesRules.Kind.PHOTO -> lum(ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ -> val (w, h) = Jpeg.fit(info.size.width, info.size.height, W); d.setTargetSize(w, h); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE })
    EyesRules.Kind.PDF -> firstPage(f, W)?.let(::lum)
    EyesRules.Kind.TEXT -> page(Eyes.rules.decode(f.inputStream().use { it.readNBytes(20_000) }))
    else -> null }
  fun firstPage(f: File, long: Int): Bitmap? = runCatching { PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> r.openPage(0).use { p -> val (w, h) = Jpeg.fit(p.width * 4, p.height * 4, long)
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }.getOrNull()
  private fun lum(b: Bitmap): FloatArray { val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
    return cells(FloatArray(w * h) { val c = px[it]; ((c shr 16 and 255) * .299f + (c shr 8 and 255) * .587f + (c and 255) * .114f) / 255f }, w, h) }
}

/**
 * The thing waiting to be sent, in the writing area: the real picture, so they always know which one it is, beside the
 * same picture in Pip's lights, the way he will see it. A page shows its first page; a text file its lines.
 */
@Composable fun HeldThing(h: Held, s: Skin, drop: () -> Unit) {
  val kind = remember(h) { Eyes.rules.kind(h.mime, h.name) }
  val pic by produceState<ImageBitmap?>(null, h) { value = withContext(Dispatchers.IO) { h.file?.let { f -> runCatching { when (kind) {
    EyesRules.Kind.PHOTO -> ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ -> val (w, hh) = Jpeg.fit(info.size.width, info.size.height, 360); d.setTargetSize(w, hh) }.asImageBitmap()
    EyesRules.Kind.PDF -> Halftone.firstPage(f, 360)?.asImageBitmap()
    else -> null } }.getOrNull() } } }
  val lights by produceState<FloatArray?>(null, h, s.ink) { value = withContext(Dispatchers.IO) { h.file?.let { f -> runCatching { Halftone.of(f, kind) }.getOrNull()?.let { Halftone.inked(it, s.ink.luminance() < s.paper.luminance()) } } } }
  val pages = remember(h) { if (kind == EyesRules.Kind.PDF) h.file?.let { f -> runCatching { PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount } }.getOrNull() } else null }
  val title = when (kind) { EyesRules.Kind.PHOTO -> "Your photo"; else -> h.name.substringBeforeLast('.').ifBlank { "Your file" } }
  val line = when (kind) { EyesRules.Kind.PHOTO -> "Ready"; EyesRules.Kind.PDF -> pages?.let { if (it == 1) "One page" else "$it pages" } ?: "A document"; EyesRules.Kind.TEXT -> "Words to read"; else -> "I can't read this kind" }
  // no frame around the row: the photo's own edge is the one line here, so there is no box in a box (DESIGN.md 2)
  Row(Modifier.fillMaxWidth().padding(bottom = Gap.s).semantics(mergeDescendants = true) { contentDescription = "$title, $line" }, Arrangement.spacedBy(Gap.m), Alignment.CenterVertically) {
    Box(Modifier.size(76.dp).clip(Calm.EDGE).border(Calm.BORDER, s.ink, Calm.EDGE), Alignment.Center) {
      val p = pic; if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Glyph(if (kind == EyesRules.Kind.PHOTO) Glyphs.IMAGE else Glyphs.NOTE, s.ink, Modifier.size(34.dp)) }
    Canvas(Modifier.size(width = 76.dp, height = 57.dp)) { val l = lights ?: return@Canvas; val u = size.width / COLS
      for (j in 0 until ROWS) for (i in 0 until COLS) { val r = u * .9f * l[j * COLS + i]; if (r > .3f) drawRoundRect(s.ink, Offset(i * u + (u - r) / 2, j * u + (u - r) / 2), Size(r, r), CornerRadius(r * .22f)) } }
    Column(Modifier.weight(1f)) { BasicText(title, style = s.title(), maxLines = 2, overflow = TextOverflow.Ellipsis); BasicText(line, style = s.line(), maxLines = 1) }
    Pixels(CLOSE, "Spit it out", s.ink) { drop() } } }
