package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import android.app.*
import android.app.SearchManager
import android.content.*
import android.graphics.*
import android.media.*
import android.media.session.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.math.*

/** Only so that Android lets him see and steer the music players. He never reads a notification: nothing here looks at them. */
class Ears : NotificationListenerService() { override fun onListenerConnected() { Tunes.start() } }

class Playing(val pkg: String, val app: String, val title: String, val artist: String, val album: String, val length: Long, private val pos: Long, private val stamp: Long, private val speed: Float, val on: Boolean) {
  /** Where the song is now, also between the player's own reports. */
  fun at(): Long { val p = if (on) pos + ((SystemClock.elapsedRealtime() - stamp) * speed).toLong() else pos; return if (length > 0) p.coerceIn(0, length) else max(0, p) }
  val sig get() = "$pkg|$title|$artist" }

/** What the music players on this phone are doing, through Android's own media sessions. Any player that shows up in the system's media controls works. */
object Tunes {
  var now by mutableStateOf<Playing?>(null); private set
  /** The cover as lights: one brightness per light, N by N. The one before stays for the change from one to the other. */
  const val N = 20
  var cover by mutableStateOf<FloatArray?>(null); private set; var before: FloatArray? = null; private set; var coverAt = 0L; private set
  private var bits: String? = null; private var coverKey = ""; private var stopAt = 0L
  private val c get() = Store.app; private val ears get() = ComponentName(c, Ears::class.java)
  val access get() = runCatching { c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(ears) }.getOrDefault(false)
  val show get() = now?.let { it.title.isNotEmpty() && (it.on || System.currentTimeMillis() - stopAt < 10 * 60_000) } == true
  private val main = Handler(Looper.getMainLooper()); private var msm: MediaSessionManager? = null; private var all = listOf<MediaController>(); private var ctl: MediaController? = null
  private val cb = object : MediaController.Callback() { override fun onPlaybackStateChanged(s: PlaybackState?) { pick() }; override fun onMetadataChanged(m: MediaMetadata?) { pick() }; override fun onSessionDestroyed() { main.post { refresh() } } }
  /** The player being followed, so that the party can see what kind of sound it plays. */
  val session: MediaController? get() = ctl
  private val changed = MediaSessionManager.OnActiveSessionsChangedListener { use(it ?: emptyList()) }

  fun start() { if (!access) return; if (msm != null) return refresh(); val m = c.getSystemService(MediaSessionManager::class.java)
    try { m.addOnActiveSessionsChangedListener(changed, ears, main); msm = m; use(m.getActiveSessions(ears)) } catch (e: SecurityException) { msm = null } }
  private fun refresh() { val m = msm ?: return; try { use(m.getActiveSessions(ears)) } catch (e: SecurityException) { msm = null; all = emptyList(); ctl = null; now = null } }
  private fun use(l: List<MediaController>) { all.forEach { runCatching { it.unregisterCallback(cb) } }; all = l; l.forEach { it.registerCallback(cb, main) }; pick() }
  private fun playing(m: MediaController) = m.playbackState?.state in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)
  /** Counts the players' own reports, so that an answer is always about what came after the request. */
  private var heard = 0
  private fun pick() { heard++; val m = all.firstOrNull { playing(it) } ?: all.firstOrNull { it.packageName == ctl?.packageName } ?: all.firstOrNull(); ctl = m
    val md = m?.metadata; if (m == null || md == null) { if (now?.on == true) stopAt = System.currentTimeMillis(); now = null; return }
    val st = m.playbackState; val on = playing(m); fun s(k: String) = md.getString(k)?.trim().orEmpty()
    val p = Playing(m.packageName, Acts.label(m.packageName), s(MediaMetadata.METADATA_KEY_TITLE).ifEmpty { s(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }, s(MediaMetadata.METADATA_KEY_ARTIST).ifEmpty { s(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).ifEmpty { s(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) } },
      s(MediaMetadata.METADATA_KEY_ALBUM), md.getLong(MediaMetadata.METADATA_KEY_DURATION), st?.position ?: 0, st?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(), st?.playbackSpeed?.takeIf { it > 0 } ?: 1f, on)
    val was = now; if (was?.on == true && !on) stopAt = System.currentTimeMillis()
    now = p; if (on) Store.prefs.edit().putString("tune_app", m.packageName).apply(); paint(md, p)
    if (was?.sig != p.sig || was.on != p.on) Keep.refresh() }

  // ---- the cover, as Pip's lights
  private fun paint(md: MediaMetadata, p: Playing) { val bm = listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON).firstNotNullOfOrNull { md.getBitmap(it) }
    val uri = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI).firstNotNullOfOrNull { md.getString(it)?.takeIf { s -> s.isNotBlank() } }
    val key = "${p.pkg}|${p.album}|${p.title}|${bm?.generationId}|${bm?.width}|$uri"; if (key == coverKey) return; coverKey = key
    val small = bm?.let { runCatching { shrink(it) }.getOrNull() }
    Brain.scope.launch { val src = small ?: uri?.let { withContext(Dispatchers.IO) { load(it) } }; val l = src?.let { withContext(Dispatchers.Default) { lights(it, N) } }; val a = src?.let { withContext(Dispatchers.Default) { art(it) } }
      if (coverKey != key) return@launch; before = cover; cover = l; bits = a; coverAt = SystemClock.uptimeMillis(); Keep.refresh() } }
  private fun shrink(b: Bitmap): Bitmap { val s = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b; val side = min(s.width, s.height)
    return Bitmap.createScaledBitmap(Bitmap.createBitmap(s, (s.width - side) / 2, (s.height - side) / 2, side, side), 96, 96, true) }
  private fun load(u: String): Bitmap? = runCatching { val uri = Uri.parse(u)
    val raw = if (uri.scheme == "http" || uri.scheme == "https") okhttp3.OkHttpClient().newCall(okhttp3.Request.Builder().url(u).build()).execute().use { r -> if (r.isSuccessful) r.body.bytes().takeIf { it.size < 4_000_000 } else null }
      else c.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    raw?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let(::shrink) }.getOrNull()
  /** Brightness per light. Stretched between the cover's own darkest and brightest parts, so a dim or washed-out cover still uses every size of light. */
  fun lights(src: Bitmap, n: Int): FloatArray { val k = 4; val s = Bitmap.createScaledBitmap(src, n * k, n * k, true); val w = n * k; val px = IntArray(w * w); s.getPixels(px, 0, w, 0, 0, w, w)
    val v = FloatArray(n * n) { q -> val i = q % n; val j = q / n; var sum = 0f
      for (y in 0 until k) for (x in 0 until k) { val p = px[(j * k + y) * w + i * k + x]; sum += .2126f * (p shr 16 and 255) + .7152f * (p shr 8 and 255) + .0722f * (p and 255) }; sum / (k * k * 255f) }
    val o = v.sorted(); var lo = o[(v.size * .03f).toInt()]; var hi = o[min(v.size - 1, (v.size * .97f).toInt())]; if (hi - lo < .14f) { val m = (hi + lo) / 2; lo = m - .07f; hi = m + .07f }
    return FloatArray(v.size) { ((v[it] - lo) / (hi - lo)).coerceIn(0f, 1f) } }
  /** The cover as a card picture (24 by 24, one bit a light, ordered dither), for the card on the home screen. */
  private fun art(src: Bitmap): String { val l = lights(src, 24); val bayer = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5); val b = ByteArray(72)
    for (q in 0 until 576) if (l[q] > (bayer[(q / 24 % 4) * 4 + q % 24 % 4] + .5f) / 16f) b[q shr 3] = (b[q shr 3].toInt() or (1 shl (7 - (q and 7)))).toByte()
    return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP) }
  /** The song as a card, for a home screen widget that has no card of its own. */
  fun card(): Msg? { val p = now?.takeIf { show } ?: return null
    return Msg("tune", false, "", card = CardData(JSONObject().put("kind", "music").put("title", p.title).put("subtitle", listOf(p.artist, p.app).filter { it.isNotEmpty() }.joinToString(" · ")).putOpt("art", bits))) }

  // ---- what the agent asks
  suspend fun act(o: JSONObject): Did { start(); return when (val w = o.optString("do")) { "now" -> nowDid(); "play" -> play(o); else -> steer(w) } }
  private fun words(p: Playing?) = p?.let { "${if (it.on) "Playing" else "Paused"}: ${it.title.ifEmpty { "something" }}${if (it.artist.isNotEmpty()) " by ${it.artist}" else ""}, in ${it.app}" + (if (it.length > 0) ", ${clock(it.at())} of ${clock(it.length)}" else "") + "." } ?: "Nothing is playing."
  fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
  private fun nowData(p: Playing?) = p?.let { data("title" to it.title, "artist" to it.artist, "album" to it.album, "app" to it.app, "playing" to it.on, "at" to it.at() / 1000, "length" to it.length / 1000) } ?: JSONObject()
  private fun nowDid(): Did { if (!access) { Hands.ask(Need.MEDIA); return Did(false, "I can't see what's playing: notification access is off. I've asked them on the phone; try again once it's on.", data("needs" to "media")) }
    return Did(true, words(now), nowData(now)) }
  private suspend fun until(ms: Long, done: () -> Boolean) = withTimeoutOrNull(ms) { while (!done()) delay(150); true } == true

  private suspend fun steer(w: String): Did { val m = ctl
    if (!access || m == null) { // the media keys reach whichever player is active, but then nothing can be seen
      val key = when (w) { "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
      val am = c.getSystemService(AudioManager::class.java); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)); if (!access) Hands.ask(Need.MEDIA)
      return Did(true, "I pressed the phone's $w key. " + if (!access) "Without notification access I can't see whether a player listened; I've asked them to switch it on." else "No player shows itself, so I can't see whether anything listened.", data("seen" to false)) }
    val was = now; val t = m.transportControls; val n0 = heard
    when (w) { "pause" -> t.pause(); "resume" -> t.play(); "next" -> t.skipToNext(); else -> t.skipToPrevious() }
    val ok = until(3500) { val p = now; heard > n0 && when (w) { "pause" -> p?.on == false; "resume" -> p?.on == true; "previous" -> p != null && (p.sig != was?.sig || p.at() < 4000); else -> p != null && p.sig != was?.sig } }
    return if (ok) Did(true, words(now), nowData(now)) else Did(false, "I asked ${Acts.label(m.packageName)} to $w, but nothing changed. ${words(now)}", nowData(now)) }
  /** For the buttons on the card. */
  fun press(w: String) { val t = ctl?.transportControls ?: return; when (w) { "pause" -> t.pause(); "resume" -> t.play(); "next" -> t.skipToNext(); "previous" -> t.skipToPrevious() } }
  fun openPlayer(a: android.app.Activity) { val p = now ?: return
    val ok = runCatching { ctl?.sessionActivity?.send(a, 0, null, null, null, null, ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()) != null }.getOrDefault(false)
    if (!ok) runCatching { c.packageManager.getLaunchIntentForPackage(p.pkg)?.let { a.startActivity(it) } } }

  private suspend fun play(o: JSONObject): Did { val q = o.optString("query"); val link = o.optString("link"); val name = o.optString("name")
    if (q.isEmpty() && link.isEmpty()) return Did(false, "Say what to play: a search, a link, or both.")
    val named = if (name.isNotEmpty()) Acts.find(name).firstOrNull() ?: return Did(false, "There's no app called \"$name\" on this phone.", data("missing" to true)) else null
    val pkg = named?.pkg ?: link.takeIf { it.isNotEmpty() }?.let { opener(it) } ?: ctl?.packageName ?: Store.prefs.getString("tune_app", null) ?: player()
    val app = pkg?.let { Acts.label(it) } ?: "the music app"; val was = now; val tried = mutableListOf<String>()
    fun started() = now?.let { it.on && (it.sig != was?.sig || was?.on != true) && (pkg == null || it.pkg == pkg) } == true
    // a player that is already running can be asked directly, also with Pip out of sight
    val live = all.firstOrNull { it.packageName == pkg }
    if (q.isNotEmpty() && link.isEmpty() && live != null) { live.transportControls.playFromSearch(q, Bundle()); tried += "asked $app to find and play it"; if (until(4500, ::started)) return played(q, tried) }
    if (link.isNotEmpty()) { val u = Uri.parse(link); if (u.scheme?.lowercase() in setOf("intent", "file", "content", "javascript", "data")) return Did(false, "I don't open that kind of link.")
      // a track link opens in its app; on Spotify Premium it reportedly starts playing
      Hands.show(Intent(Intent.ACTION_VIEW, u).apply { if (named != null) setPackage(named.pkg) }, app)?.let { return it }; tried += "opened the link in $app" }
    else if (q.isNotEmpty()) { val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, q).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
      if (pkg != null) i.setPackage(pkg); Hands.show(i, app)?.let { return if (tried.isEmpty()) it else Did(false, "I asked $app to play it, but nothing started, and I couldn't open it either. ${it.text}", it.data) }; tried += "asked $app to search for \"$q\"" }
    if (!access) { Hands.ask(Need.MEDIA); return Did(true, "I ${tried.joinToString(", then ")}, but I can't see whether it plays: notification access is off. I've asked them to switch it on. Don't say it's playing.", data("seen" to false)) }
    if (until(9000, ::started)) return played(q, tried)
    val open = "$app is open" + (if (q.isNotEmpty()) " with \"$q\"" else "") + ", but nothing is playing yet"
    return if (Screen.on) Did(false, "$open. Screen control is on: read the screen and tap the right song, then check with music now.", data("started" to false, "screen" to true, "app" to app))
    else Did(false, "$open. Tell them one tap on the song is needed. (With Using apps for you switched on, you could do that tap.)", data("started" to false, "screen" to false, "app" to app)) }
  private fun played(q: String, tried: List<String>): Did { val p = now; Party.mine(p?.sig); val hay = Hands.norm("${p?.title} ${p?.artist} ${p?.album}"); val w = Hands.norm(q).split(' ').filter { it.length > 2 }
    val fits = w.isEmpty() || w.count { hay.contains(it) } * 2 >= w.size
    return Did(true, "I ${tried.joinToString(", then ")}. ${words(p)}" + if (fits) "" else " That may not be what they asked for; check with them.", nowData(p).put("fits", fits)) }
  /** The app that opens this link, unless it is only a chooser. */
  private fun opener(link: String) = c.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)), 0)?.activityInfo?.packageName?.takeIf { it != "android" }
  private fun player() = c.packageManager.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0).map { it.activityInfo.packageName }.distinct().singleOrNull()
}

private val PREV = listOf("1000001", "1000011", "1000111", "1001111", "1000111", "1000011", "1000001"); private val NEXT = PREV.map { it.reversed() }
private val PLAY = listOf("1100000", "1111000", "1111110", "1111111", "1111110", "1111000", "1100000"); private val PAUSE = List(7) { "1110111" }
@Composable private fun Glyph(rows: List<String>, label: String, s: Skin, f: () -> Unit) { val b = buzz()
  Canvas(Modifier.size(52.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label) { b(Hap.CONTEXT_CLICK); f() }.semantics { contentDescription = label }) { val u = 2.8.dp.toPx(); val x0 = (size.width - u * rows[0].length) / 2; val y0 = (size.height - u * rows.size) / 2
    rows.forEachIndexed { j, r -> r.forEachIndexed { i, x -> if (x == '1') drawRect(s.ink, Offset(x0 + i * u, y0 + j * u), Size(u * .88f, u * .88f)) } } } }

/** What is playing, with the cover drawn in his own square lights: one colour, the size of each light is its brightness. While it plays, light moves through them. */
@Composable fun NowPlaying(s: Skin, m: Modifier = Modifier) { val p = Tunes.now ?: return; val a = LocalContext.current as? android.app.Activity
  val clock = remember { mutableFloatStateOf(0f) }; LaunchedEffect(Unit) { while (true) { withFrameNanos { clock.floatValue = it / 1e9f }; Party.pace() } }
  val pos by produceState(p.at(), p) { while (true) { value = p.at(); delay(500) } }
  val edge = RoundedCornerShape(8.dp); val who = listOf(p.artist, p.app).filter { it.isNotEmpty() }.joinToString(" · ")
  Row(m.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.ink, edge).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Canvas(Modifier.size(124.dp).clip(RoundedCornerShape(9.dp)).background(if (Colours.black) s.paper else s.ink).clickable(role = Role.Button, onClickLabel = "Open ${p.app}") { a?.let(Tunes::openPlayer) }
      .semantics { contentDescription = "Cover of ${p.album.ifEmpty { p.title }}, drawn in lights" }) {
      val n = Tunes.N; val u = size.width / n; val now = Tunes.cover; val old = Tunes.before; val t = clock.floatValue; val calm = Brain.calm
      val k = if (calm) 1f else ((SystemClock.uptimeMillis() - Tunes.coverAt) / 1100f).coerceIn(0f, 1f); val moving = p.on && !calm
      val sweep = (t * .32f).mod(1f) * (n * 2.6f) - n * .3f
      for (j in 0 until n) for (i in 0 until n) { val q = j * n + i
        // a light without a cover is a soft note of music
        val target = now?.get(q) ?: if (hypot(i - 8.5f, j - 13.5f) < 2.6f || i in 10..11 && j in 4..13 || i in 11..14 && j in 4..5) .9f else .12f
        val from = old?.get(q) ?: .12f; val n1 = sin(i * 12.9898f + j * 78.233f) * 43758.547f; val mix = ((k * 1.6f - (n1 - floor(n1)) * .6f)).coerceIn(0f, 1f)
        var v = from + (target - from) * mix
        // a slow ripple, and now and then a glint passing across, as on a lit screen
        if (moving) v = v * (1f + .14f * sin(i * .55f + j * .38f - t * 2.4f)) + exp(-((i + j * .6f - sweep) / 2.2f).pow(2)) * (.12f + .25f * v)
        val r = u * (.12f + .80f * v.coerceIn(0f, 1f)); drawRoundRect(if (Colours.black) s.ink else s.paper, Offset(i * u + (u - r) / 2, j * u + (u - r) / 2), Size(r, r), CornerRadius(r * .22f)) } }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
      BasicText(p.title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, s.t(21, 800, lh = 1.12f), maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (who.isNotEmpty()) BasicText(who, style = s.t(15, 700), maxLines = 1, overflow = TextOverflow.Ellipsis)
      val f = if (p.length > 0) (pos.toFloat() / p.length).coerceIn(0f, 1f) else 0f
      Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(10.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f); stateDescription = if (p.length > 0) "${Tunes.clock(pos)} of ${Tunes.clock(p.length)}" else "" }) {
        val u = 9.dp.toPx(); val cnt = (size.width / u).toInt(); val head = (f * cnt).toInt(); val t = clock.floatValue
        for (i in 0 until cnt) { val r = u * when { i < head -> .78f; i == head && p.on && !Brain.calm -> .4f + .3f * (.5f + .5f * sin(t * 6f)); i == head -> .55f; else -> .22f }; drawRect(s.ink, Offset(i * u + (u - r) / 2, (size.height - r) / 2), Size(r, r)) } }
      if (p.length > 0) BasicText("${Tunes.clock(pos)} / ${Tunes.clock(p.length)}", Modifier.clearAndSetSemantics { }, s.t(14, 700))
      Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) { Glyph(PREV, "Previous", s) { Tunes.press("previous") }
        Glyph(if (p.on) PAUSE else PLAY, if (p.on) "Pause" else "Play", s) { Tunes.press(if (p.on) "pause" else "resume") }; Glyph(NEXT, "Next", s) { Tunes.press("next") } } } } }