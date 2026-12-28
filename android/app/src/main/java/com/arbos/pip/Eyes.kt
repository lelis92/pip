package com.arbos.pip

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants as Hap
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Just Pip's eyes on the phone: a photo, a PDF or a text file the person chose, made ready to send with their words.
 * Photos are made smaller and leave without metadata (no place, no camera, no time). A PDF with words in it is read
 * here and only its words go; a scanned one goes as a few page pictures. Nothing is sent until they press Send.
 */
object Eyes {
  /** On a computer (unit tests) there is no app, and the same file is read from the source folder. */
  val rules by lazy { EyesRules(runCatching { Store.app.assets.open("eyes.json").bufferedReader().use { it.readText() } }.getOrElse { File("src/main/assets/eyes.json").readText() }) }
  /** The chooser behind the plus, in Just Pip: camera, photos or a file. */
  var choosing by mutableStateOf(false)
  /** What goes with their words: the blocks for the service, the phone's note, and a plain line to say first (a cut). */
  class Ready(val blocks: List<JSONObject>, val note: String, val told: String?)
  class Refused(val words: String) : Exception(words)

  /** Whether Just Pip can look at this: a photo, a PDF or a text file. A voice message is not one. */
  fun can(h: Held) = h.file != null && h.print == null && rules.kind(h.mime, h.name) != EyesRules.Kind.OTHER

  suspend fun ready(h: Held, lang: String): Ready = withContext(Dispatchers.IO) {
    val f = h.file ?: throw Refused(rules.said(lang, "broken"))
    when (rules.kind(h.mime, h.name)) {
      EyesRules.Kind.PHOTO -> { val p = runCatching { photo(f) }.getOrElse { throw Refused(rules.said(lang, "broken")) }
        Ready(listOf(image(p)), rules.withPicture(rules.what(EyesRules.Kind.PHOTO, 1, h.name)), null) }
      EyesRules.Kind.PDF -> pdf(f, h.name, lang)
      EyesRules.Kind.TEXT -> words(rules.decode(f.inputStream().use { it.readNBytes(200_000) }), h.name, EyesRules.Kind.TEXT, lang) ?: throw Refused(rules.said(lang, "empty"))
      EyesRules.Kind.OTHER -> throw Refused(rules.said(lang, "cannot"))
    } }

  private fun image(jpeg: ByteArray) = JSONObject().put("type", "image").put("media_type", "image/jpeg").put("data", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))
  private fun words(text: String, name: String, kind: EyesRules.Kind, lang: String): Ready? {
    val clean = Fence.clean(text); if (clean.isBlank()) return null
    val (cut, pages) = rules.cut(clean)
    val what = rules.what(kind, 0, name)
    return Ready(listOf(JSONObject().put("type", "text").put("text", Fence.wrap("${EyesRules.FILE}, \"${Fence.clean(name).take(80)}\"", cut))), rules.withText(what), if (pages > 0) rules.said(lang, "text_cut", "pages" to "$pages") else null) }

  /** A photo as a JPEG no longer than the long side, without metadata, under the size limit. Transparent parts become white. */
  fun photo(f: File): ByteArray {
    val p = rules.photo
    for ((long, q) in listOf(p.getInt("long_side") to p.getInt("quality"), p.getInt("small_side") to p.getInt("small_quality"))) {
      val bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ -> val (w, h) = Jpeg.fit(info.size.width, info.size.height, long); d.setTargetSize(w, h); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
      val out = jpeg(bm, q); bm.recycle(); if (out.size <= p.getInt("max_bytes")) return out }
    error("too big") }
  private fun jpeg(src: Bitmap, q: Int): ByteArray {
    val flat = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888); Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(src, 0f, 0f, null) }
    val o = ByteArrayOutputStream(); flat.compress(Bitmap.CompressFormat.JPEG, q, o); flat.recycle()
    return Jpeg.clean(o.toByteArray()) }

  /** A PDF: its words when it has them (Android 15 and later can read them), otherwise the first pages as pictures. */
  private fun pdf(f: File, name: String, lang: String): Ready {
    val r = try { PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) } catch (_: SecurityException) { throw Refused(rules.said(lang, "locked")) } catch (_: Exception) { throw Refused(rules.said(lang, "broken")) }
    r.use { pdf ->
      val n = pdf.pageCount; if (n == 0) throw Refused(rules.said(lang, "empty"))
      if (Build.VERSION.SDK_INT >= 35) {
        val pages = minOf(n, rules.limits.getInt("text_pages"))
        val text = (0 until pages).joinToString("\n\n") { i -> pdf.openPage(i).use { p -> p.textContents.joinToString("\n") { it.text.orEmpty() } } }
        if (text.count { it.isLetterOrDigit() } >= 40) { val w = words(text, name, EyesRules.Kind.PDF, lang)!!
          val told = w.told ?: if (n > pages) rules.said(lang, "text_cut", "pages" to "$pages") else null
          return Ready(w.blocks, w.note, told) } }
      val pages = minOf(n, rules.limits.getInt("picture_pages")); val pg = rules.page
      val shots = (0 until pages).map { i -> pdf.openPage(i).use { p -> val (w, h) = Jpeg.fit(p.width * 4, p.height * 4, pg.getInt("long_side"))
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); bm.eraseColor(Color.WHITE); p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        image(jpeg(bm, pg.getInt("quality"))).also { bm.recycle() } } }
      return Ready(shots, rules.withPicture(rules.what(EyesRules.Kind.PDF, pages, name)), if (n > pages) rules.said(lang, "pages_cut", "n" to "$pages") else null) } }

  /** Behind the plus in Just Pip: three equal tiles, one calm choice. One line says where pictures go, every time,
   *  because this is the moment they choose. */
  @Composable fun Chooser(camera: () -> Unit, photos: () -> Unit, files: () -> Unit) {
    if (!choosing) return
    Sheet("Show me something", { choosing = false }) { s ->
      BasicText("It goes to the AI company with your words.", style = s.line())
      val tiles = listOf(Triple("Camera", CAMERA, camera), Triple("Photos", Glyphs.IMAGE, photos), Triple("File", Glyphs.NOTE, files))
      // three equal tiles while every word fits on one line; with big type, three equal rows instead (never a smaller word)
      BoxWithConstraints(Modifier.fillMaxWidth()) { val tm = rememberTextMeasurer(); val inner = with(LocalDensity.current) { ((maxWidth - Gap.s * 2) / 3 - Gap.s * 2).toPx() }
        val fits = tiles.all { tm.measure(it.first, s.label()).size.width <= inner }
        if (fits) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
          tiles.forEach { (word, glyph, go) -> val b = buzz()
            Column(Modifier.weight(1f).aspectRatio(.86f).clip(Calm.EDGE).border(Calm.BORDER, s.ink, Calm.EDGE).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); choosing = false; go() }.padding(Gap.s), Arrangement.spacedBy(Gap.s, Alignment.CenterVertically), Alignment.CenterHorizontally) {
              Glyph(glyph, s.ink, Modifier.size(44.dp)); BasicText(word, style = s.label(), maxLines = 1) } } }
        else Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
          tiles.forEach { (word, glyph, go) -> val b = buzz()
            Row(Modifier.fillMaxWidth().heightIn(min = Calm.ROW).clip(Calm.EDGE).border(Calm.BORDER, s.ink, Calm.EDGE).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); choosing = false; go() }.padding(horizontal = Gap.m, vertical = Gap.s), Arrangement.spacedBy(Gap.m), Alignment.CenterVertically) {
              Glyph(glyph, s.ink, Modifier.size(32.dp)); BasicText(word, style = s.label()) } } } }
      WayOut(CLOSE, "Close", s) { choosing = false } } }
  /** A camera on Pip's 12 by 12 grid, drawn like the others in Glyphs. */
  private val CAMERA = listOf("............", "....###.....", ".##########.", ".#........#.", ".#...##...#.", ".#..#..#..#.", ".#.#....#.#.", ".#.#....#.#.", ".#..#..#..#.", ".#...##...#.", ".##########.", "............")
}
