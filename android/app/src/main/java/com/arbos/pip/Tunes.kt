package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import android.app.*
import android.app.SearchManager
import android.content.*
import android.graphics.*
import android.media.*
import android.media.session.*
import android.media.browse.MediaBrowser
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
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
  suspend fun act(o: JSONObject): Did { start(); return when (val w = o.optString("do")) { "now" -> nowDid(); "play" -> play(o); "pause", "resume", "next", "previous" -> steer(w)
    "shuffle", "repeat" -> modeDid(w, o); "check" -> check(o); "known", "remember", "rename", "forget" -> known(w, o)
    else -> Did(false, "I don't know the music request \"${w.take(30)}\". It takes play, pause, resume, next, previous, now, shuffle, repeat, known, remember, rename, forget and check.") } }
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

  // ---- playing something, step by step, without touching the screen
  private class Trail(val at: Long = System.currentTimeMillis()) { val s = mutableListOf<Pair<String, String>>(); var ok: Boolean? = null; var player = ""
    fun add(a: String, b: String): Int { s += a to b; return s.lastIndex }; fun set(i: Int, b: String) { if (i in s.indices) s[i] = s[i].first to b }
    fun json() = JSONObject().put("at", at).put("ok", ok ?: JSONObject.NULL).put("player", player).put("steps", org.json.JSONArray(s.map { org.json.JSONArray(listOf(it.first, it.second)) })) }
  private var trail: Trail? = null
  private fun last(): Trail? = trail ?: runCatching { val j = JSONObject(Store.prefs.getString("tune_last", null) ?: return null); Trail(j.getLong("at")).also { t -> t.ok = if (j.isNull("ok")) null else j.getBoolean("ok"); t.player = j.optString("player"); val a = j.getJSONArray("steps"); for (i in 0 until a.length()) t.add(a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1)) } }.getOrNull()
  private fun installed(pkg: String) = runCatching { c.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
  /** The addressed player's report, also before Android adds a newly woken session to its active list. */
  private fun snapshot(m: MediaController): Playing? { val md = m.metadata ?: return null; val st = m.playbackState
    fun s(k: String) = md.getString(k)?.trim().orEmpty()
    return Playing(m.packageName, Acts.label(m.packageName), s(MediaMetadata.METADATA_KEY_TITLE).ifEmpty { s(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) },
      s(MediaMetadata.METADATA_KEY_ARTIST).ifEmpty { s(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) }, s(MediaMetadata.METADATA_KEY_ALBUM), md.getLong(MediaMetadata.METADATA_KEY_DURATION),
      st?.position ?: 0L, st?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(), st?.playbackSpeed?.takeIf { it > 0 } ?: 1f, playing(m)) }
  private fun playingNow(m: MediaController) = runCatching { playing(m) }.getOrDefault(false)
  private fun sigOf(m: MediaController) = runCatching { val md = m.metadata; "${m.packageName}|${md?.getString(MediaMetadata.METADATA_KEY_TITLE)}|${md?.getString(MediaMetadata.METADATA_KEY_ARTIST)}" }.getOrDefault("")

  private suspend fun play(o: JSONObject): Did { val tr = Trail(); trail = tr
    try { val d = playIt(o, tr); tr.ok = d.ok; return d }
    catch (e: CancellationException) { tr.add("stopped", "the request was cancelled"); throw e } catch (e: Exception) { tr.add("error", e.javaClass.simpleName); throw e }
    finally { runCatching { Store.prefs.edit().putString("tune_last", tr.json().toString()).apply() } } }

  private suspend fun playIt(o: JSONObject, tr: Trail): Did { val t0 = SystemClock.elapsedRealtime(); fun left() = 22_000 - (SystemClock.elapsedRealtime() - t0)
    val q = o.optString("query").trim(); var link = o.optString("link").trim(); val name = o.optString("name"); var kind = MusicLinks.kindWord(o.optString("kind")); val shuffle = o.optString("shuffle").isNotBlank() && Modes.on(o.optString("shuffle"))
    if (q.isEmpty() && link.isEmpty()) return Did(false, "Say what to play: a search, a link, or both.")
    if (link.isNotEmpty() && Uri.parse(link).scheme?.lowercase() in setOf("intent", "file", "content", "javascript", "data")) return Did(false, "I don't open that kind of link.")
    val named = if (name.isNotEmpty()) Acts.find(name).firstOrNull() ?: return Did(false, "There's no app called \"$name\" on this phone.", data("missing" to true)) else null
    var entry: Entry? = null
    if (link.isEmpty()) { val (m, many) = Known.book.match(q)
      if (many) return Did(false, "Several of the known music fit \"${q.take(60)}\": ${m.joinToString { "\"" + it.name + "\"" }}. Ask which one they mean, then ask again with that name.", data("ambiguous" to true))
      if (m.isNotEmpty()) { entry = m[0]; link = entry.link; if (kind.isEmpty()) kind = entry.kind; tr.add("known music", "the name matched something they shared to Pip") } }
    else Known.book.via(link)?.let { entry = it }
    if (entry == null && link.isEmpty() && kind == "playlist" && Regex("\\b(my|mine|our|own)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q))
      return Did(false, "I don't know that personal playlist yet. Share it once from the music app to Pip (Share, then Pip), tell me what to call it, and I can use that name. I haven't asked the player to guess.", data("needs_link" to true))
    tr.add("request", "kind ${kind.ifEmpty { "not said" }}, ${if (link.isNotEmpty()) "link " + MusicLinks.kind(link).ifEmpty { "of unclear kind" } + (if (MusicLinks.spotifyUri(link) != null) " (Spotify form known)" else "") else "words only"}${if (shuffle) ", shuffle wanted" else ""}")
    val pkg = named?.pkg ?: entry?.pkg?.takeIf { it.isNotEmpty() && installed(it) } ?: link.takeIf { it.isNotEmpty() }?.let { l -> MusicLinks.appFor(l).firstOrNull(::installed) ?: opener(l) } ?: ctl?.packageName ?: Store.prefs.getString("tune_app", null) ?: player()
    val app = pkg?.let { Acts.label(it) } ?: "the music app"; tr.player = pkg.orEmpty()
    val cameFromPip = Brain.front || Screen.on
    if (!access) { Hands.ask(Need.MEDIA); tr.add("notification access", "off, so I can't see or ask a running player anything")
      val i = if (link.isNotEmpty()) Intent(Intent.ACTION_VIEW, Uri.parse(link)).apply { if (named != null || pkg != null) setPackage(pkg) } else Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, q).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").apply { if (pkg != null) setPackage(pkg) }
      Hands.show(i, app)?.let { return Did(false, "Notification access is off, so nothing else works well: I've asked them to switch it on (one switch in Pip) and I couldn't open $app either; ask again once it is on. ${it.text}", it.data.put("needs", "media")) }
      tr.add("open", "opened $app with the request; I can't see whether it plays")
      return Did(false, "Notification access is off, so I could only open $app and can't see whether anything plays; I've asked them to switch it on, so ask again once it is on. Don't say it's playing.", data("seen" to false, "needs" to "media")) }
    // 1. a player that is already running is asked directly, with Pip out of sight
    var live: MediaController? = all.firstOrNull { it.packageName == pkg } ?: if (pkg == null) ctl else null
    var browser: MediaBrowser? = null; var opened = false; var mine = false
    try {
      if (live == null && pkg != null) { tr.add("player", "$app is not running (it shows no media session)")
        // 2. wake it without showing it: through its media service if that accepts Pip, then with a media button
        val w = browse(pkg, tr); live = w.first; browser = w.second; mine = live != null
        if (live == null) live = button(pkg, tr, ::left)
        // 3. only then open it
        if (live == null) { val i = (if (link.isNotEmpty()) Intent(Intent.ACTION_VIEW, Uri.parse(link)) else c.packageManager.getLaunchIntentForPackage(pkg)?.let { Intent(it) } ?: Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, q)).apply { setPackage(pkg) }
          Hands.show(i, app, stayWithPip = true)?.let { tr.add("open", "Pip is out of sight, so Android needs a tap on a notice to open $app"); return Did(false, "I couldn't wake $app without showing it, and Android only lets Pip open it while Pip is in view, so I put up a notice: one tap on it opens $app, then ask me again. ${it.text}", it.data) }
          opened = true; val k = tr.add("open", "opened $app on screen"); if (until(minOf(4500, left()), { all.any { it.packageName == pkg } })) { live = all.firstOrNull { it.packageName == pkg }; tr.set(k, "opened $app on screen, and its session appeared") } else tr.set(k, "opened $app on screen, but no media session appeared") } }
      val m = live
      if (m == null) { return finish(opened, cameFromPip, tr, Did(false, "I couldn't reach ${if (pkg != null) app else "any music app"}: it isn't running, its media service refused Pip, and opening it brought up no player, so ask them to start $app and play anything once, then ask me again.", data("started" to false, "app" to app))) }
      if (all.none { it.packageName == m.packageName }) m.registerCallback(cb, main)
      val acts = runCatching { m.playbackState?.actions }.getOrNull()
      tr.add("player's own report", "${stateName(m.playbackState?.state)}; it lists: ${acts?.let { Modes.actionNames(it).joinToString(", ").ifEmpty { "no play requests" } } ?: "nothing yet"}")
      val plan = Plan.steps(link, q, kind, acts, entry?.via?.takeIf { it.isNotEmpty() })
      val before = sigOf(m); val wasOn = playingNow(m); val n0 = heard; val t = m.transportControls
      fun started() = heard > n0 && playingNow(m) && m.metadata != null && (sigOf(m) != before || !wasOn)
      var win = -1; val sent = mutableListOf<String>()
      for ((i, st) in plan.withIndex()) { if (left() < 1500) { tr.add("stopped early", "out of time before: ${st.words}"); break }
        val ex = Bundle().apply { st.extras.forEach { (k, v) -> putString(k, v) } }
        when (st.how) { "uri" -> t.playFromUri(Uri.parse(st.arg), ex); "mediaId" -> t.playFromMediaId(st.arg, ex); else -> t.playFromSearch(st.arg, ex) }
        val label = when (st.how) { "uri" -> "playFromUri with ${st.words}"; "mediaId" -> "playFromMediaId with ${st.words}"; else -> "playFromSearch, ${st.words}" } + when (st.advertised) { true -> " (listed by the player)"; false -> " (not in its list, tried anyway)"; null -> "" }
        val k = tr.add(label, "sent"); sent += st.how
        val last = i == plan.lastIndex
        if (until(minOf(if (last) 4500L else 2300L, maxOf(300L, left())), ::started)) { tr.set(k, if (i == 0) "confirmed: the player reported it playing" else "the player reported playback; an earlier request may have answered late"); win = i; break } else tr.set(k, "no report of playing within ${if (last) "4.5" else "2.3"} s") }
      if (win < 0) {
        val ask = if (Screen.on) "As a last resort, since screen control is on, read the screen and tap the song, then check with music now." else "As a last resort, if they switch on Using apps for you, I could tap it for them, but only if they want that."
        val ways = plan.joinToString(" and ") { when (it.how) { "uri" -> "a link request"; "mediaId" -> "a media-id request"; else -> "a search request" } }
        return finish(opened, cameFromPip, tr, Did(false, "$app gave no fresh playback report confirming this request within the time I waited. I sent ${plan.size} requests ($ways); it may have ignored them, shown results only, or be answering late. I cannot confirm that the requested music started. The person can pick it in $app themselves; pause, skip and now may still work. $ask",
          data("started" to false, "app" to app, "sent" to org.json.JSONArray(sent), "player_lists_play_from" to (acts?.let { (it and (Plan.FROM_URI or Plan.FROM_ID or Plan.FROM_SEARCH)) != 0L } ?: JSONObject.NULL)))) }
      val reported = snapshot(m)
      Party.mine(reported?.sig)
      val won = plan[win]
      if (link.isNotEmpty() && win == 0) Known.book.worked(link, won.how, m.packageName, if (entry?.name.isNullOrEmpty()) q else entry!!.name)
      val said = "$app reported new playback after ${when (won.how) { "uri" -> "playFromUri with ${won.words}"; "mediaId" -> "playFromMediaId with ${won.words}"; else -> "playFromSearch, ${won.words}" }}" + if (win > 0) " ($win earlier request${if (win > 1) "s" else ""} got no report in time; I cannot tell which request answered)" else ""
      var mode = ""; var shuffleConfirmed: Boolean? = null; if (shuffle) { val r = setMode(m, "shuffle", "on"); shuffleConfirmed = r.confirmed; mode = " " + r.text; tr.add("shuffle", r.text) }
      val fits: Boolean? = if (link.isNotEmpty() || kind in setOf("playlist", "genre")) null else run { val p = reported; val hay = Hands.norm("${p?.title} ${p?.artist} ${p?.album}"); val w = Hands.norm(q).split(' ').filter { it.length > 2 }; w.isEmpty() || w.count { hay.contains(it) } * 2 >= w.size }
      return finish(opened, cameFromPip, tr, Did(true, "$said. ${words(reported)}$mode" + (if (kind == "playlist" || kind == "album") " I can see the song it reports, but its report does not verify the whole ${kind} queue." else "") + (if (fits == false) " That may not be what they asked for; check with them." else ""), nowData(reported).put("fits", fits ?: JSONObject.NULL).put("how", if (win == 0) won.how else JSONObject.NULL).put("shuffle", if (shuffle) shuffleConfirmed ?: JSONObject.NULL else JSONObject.NULL))) }
    finally { if (mine) browser?.let { runCatching { it.disconnect() } }; live?.let { if (all.none { a -> a.packageName == it.packageName }) runCatching { it.unregisterCallback(cb) } } } }

  /** After the player was shown on screen, go back to Pip if Android lets it. */
  private suspend fun finish(opened: Boolean, cameFromPip: Boolean, tr: Trail, d: Did): Did { if (!opened || !cameFromPip) return d
    val k = tr.add("return to Pip", "asked"); delay(600); runCatching { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }; delay(700)
    tr.set(k, if (Brain.front) "back in Pip" else "Android kept the player in front, so Pip stayed behind it")
    return if (Brain.front) d else Did(d.ok, d.text + " Android kept the player on screen; Pip is behind it.", d.data) }
  private fun stateName(s: Int?) = when (s) { PlaybackState.STATE_PLAYING -> "playing"; PlaybackState.STATE_PAUSED -> "paused"; PlaybackState.STATE_BUFFERING -> "buffering"; PlaybackState.STATE_STOPPED -> "stopped"; PlaybackState.STATE_ERROR -> "in an error state"; PlaybackState.STATE_NONE, null -> "no state reported"; else -> "state $s" }

  /** Asks the player's media service to let Pip connect. A player that trusts Pip starts its session without being shown; most only accept apps they know. */
  private suspend fun browse(pkg: String, tr: Trail): Pair<MediaController?, MediaBrowser?> {
    val svc = runCatching { c.packageManager.queryIntentServices(Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0).firstOrNull()?.serviceInfo }.getOrNull()
    if (svc == null) { tr.add("wake through its media service", "it shows none to Pip"); return null to null }
    var ctrl: MediaController? = null; var failed = false; var b: MediaBrowser? = null
    val k = tr.add("wake through its media service", "asked")
    try { b = MediaBrowser(c, ComponentName(svc.packageName, svc.name), object : MediaBrowser.ConnectionCallback() {
      override fun onConnected() { ctrl = runCatching { MediaController(c, b!!.sessionToken) }.getOrNull(); if (ctrl == null) failed = true }
      override fun onConnectionFailed() { failed = true } }, null); b.connect() } catch (e: Exception) { failed = true }
    until(2500) { ctrl != null || failed }
    return if (ctrl != null) { tr.set(k, "accepted Pip, so its session is reachable without showing it"); ctrl to b } else { tr.set(k, if (failed) "refused Pip (players usually only accept apps they know)" else "no answer within 2.5 s"); runCatching { b?.disconnect() }; null to null } }
  /** A play key sent to the player's own button receiver, which starts its session if it can. */
  private suspend fun button(pkg: String, tr: Trail, left: () -> Long): MediaController? {
    val rec = runCatching { c.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg), 0).firstOrNull()?.activityInfo }.getOrNull()
    if (rec == null) { tr.add("wake with the media button", "it shows no button receiver to Pip"); return null }
    val k = tr.add("wake with the media button", "sent")
    for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) runCatching { c.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(rec.packageName, rec.name)).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY))) }
    return if (until(minOf(2500L, maxOf(300L, left() - 12_000)), { all.any { it.packageName == pkg } })) { tr.set(k, "sent, and its session appeared"); all.firstOrNull { it.packageName == pkg } } else { tr.set(k, "sent, but no session appeared"); null } }

  // ---- shuffle and repeat
  class Mode(val sent: Boolean, val confirmed: Boolean?, val text: String)
  private suspend fun modeDid(w: String, o: JSONObject): Did { val want = o.optString("state").trim().lowercase()
    if (want !in setOf("on", "off", "all", "one") || (w == "shuffle" && want !in setOf("on", "off"))) return Did(false, "Say state on or off${if (w == "repeat") " (or one)" else ""}.")
    if (!access) { Hands.ask(Need.MEDIA); return Did(false, "I can't see or steer any player: notification access is off. I've asked them to switch it on; try again once it is.", data("needs" to "media")) }
    val m = ctl ?: return Did(false, "No player is running that I can steer, so I can't change $w; start something with music play first.", data("seen" to false))
    val r = setMode(m, w, want); return Did(r.confirmed == true, r.text, data("sent" to r.sent, "confirmed" to r.confirmed)) }
  private fun custom(m: MediaController) = runCatching { m.playbackState?.customActions.orEmpty() }.getOrDefault(emptyList())
  private fun csig(m: MediaController) = custom(m).joinToString("|") { it.action + "=" + it.name + "/" + it.icon }
  private suspend fun setMode(m: MediaController, feature: String, want: String): Mode { val app = Acts.label(m.packageName); val on = want != "off"; val shuf = feature == "shuffle"
    val compat = runCatching { MediaControllerCompat(c, MediaSessionCompat.Token.fromToken(m.sessionToken)) }.getOrNull()
    fun read(): Int = runCatching { if (shuf) compat?.shuffleMode else compat?.repeatMode }.getOrNull() ?: -1
    val wantCode = if (shuf) (if (on) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE) else when (want) { "one" -> PlaybackStateCompat.REPEAT_MODE_ONE; "off" -> PlaybackStateCompat.REPEAT_MODE_NONE; else -> PlaybackStateCompat.REPEAT_MODE_ALL }
    val acts = custom(m).map { it.action to it.name.toString() }; val (id, how) = if (!shuf && want == "one") null to "none" else Modes.choose(acts, feature, on); val sig0 = csig(m); val n0 = heard
    val flag = runCatching { m.playbackState?.actions ?: 0L }.getOrDefault(0L).let { it and (if (shuf) PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE else PlaybackStateCompat.ACTION_SET_REPEAT_MODE) != 0L }
    val word = if (shuf) "Shuffle" else "Repeat"; val state = if (on) (if (want == "one") "repeating one" else "on") else "off"
    if (how == "already") return Mode(false, true, "$word is already $state in $app: it only offers the button for the other way.")
    if (id != null) { val a = custom(m).first { it.action == id }; m.transportControls.sendCustomAction(a, a.extras)
      val seen = until(2500) { heard > n0 && (csig(m) != sig0 || read() == wantCode) }; val now = read()
      return when { now == wantCode -> Mode(true, true, "$word is $state in $app: pressed its own \"${a.name}\" button and the player reports it.")
        seen && how == "sets" && Modes.choose(custom(m).map { it.action to it.name.toString() }, feature, on).second == "already" -> Mode(true, true, "$word is $state in $app: pressed its own \"${a.name}\" button and the player's controls changed to match.")
        seen -> Mode(true, null, "I pressed $app's \"${a.name}\" button and its controls changed, but it doesn't say whether $word is now $state, so look in $app to be sure.")
        else -> Mode(true, null, "I pressed $app's \"${a.name}\" button, but it reported nothing back, so I can't tell whether $word is $state; the person can set it in $app.") } }
    // no button of its own: the standard Android request that players built on the media library understand
    if (compat == null) return Mode(false, null, "$app gives other apps no way to set $feature, so the person has to set it in $app.")
    if (shuf) compat.transportControls.setShuffleMode(wantCode) else compat.transportControls.setRepeatMode(wantCode)
    val seen = until(2500) { read() == wantCode || csig(m) != sig0 }; val now = read()
    return when { now == wantCode -> Mode(true, true, "$word is $state in $app: the standard request worked and the player reports it.")
      seen -> Mode(true, null, "I sent the standard $feature request and $app's controls changed, but it doesn't say whether $word is now $state, so look in $app to be sure.")
      flag -> Mode(true, null, "I sent the standard $feature request ($app lists it), but it reported nothing back, so I can't tell whether $word is $state; the person can set it in $app.")
      else -> Mode(true, null, "$app publishes no $feature control to other apps and I can't read its $feature state; I sent the standard request anyway, and if it didn't listen the person has to set $word in $app.") } }

  // ---- the music Pip knows by name
  private fun known(w: String, o: JSONObject): Did { val label = o.optString("label").trim(); val b = Known.book
    return when (w) {
      "known" -> { val k = b.kept(); val n = b.all().size - k.size
        if (k.isEmpty()) Did(true, "No music is kept yet. Ask them to share a playlist or album from their music app to Pip (Share, then Pip) and say what to call it${if (n > 0) "; $n link${if (n > 1) "s" else ""} that worked before are remembered" else ""}.", data("known" to org.json.JSONArray(), "recent" to n))
        else Did(true, "Known music: " + k.joinToString("; ") { "\"${it.name}\" (${it.kind.ifEmpty { "music" }})" } + ".", data("known" to org.json.JSONArray(k.map { JSONObject().put("name", it.name).put("kind", it.kind).put("app", it.pkg.takeIf { p -> p.isNotEmpty() }?.let(Acts::label) ?: JSONObject.NULL).put("worked_with", it.via.ifEmpty { JSONObject.NULL }) }), "recent" to n)) }
      "remember" -> { val r = b.add(label, o.optString("link").trim(), MusicLinks.kindWord(o.optString("kind"))); Did(r.startsWith("Kept") || r.startsWith("Updated"), r) }
      "rename" -> { val r = b.rename(label, o.optString("to")); Did(r.startsWith("Renamed"), r) }
      else -> { val r = b.remove(label); Did(r.startsWith("Forgot"), r) } } }

  // ---- the music check, for a real phone: what the player shows and what the last request did, with no songs or names
  private suspend fun check(o: JSONObject): Did { val named = o.optString("name").takeIf { it.isNotEmpty() }?.let { Acts.find(it).firstOrNull()?.pkg }
    val pkg = named ?: ctl?.packageName ?: Store.prefs.getString("tune_app", null) ?: player(); val L = mutableListOf<String>(); val d = JSONObject()
    L += "Notification access: " + if (access) "on." else "OFF. Nothing else works well without it, so ask them to switch it on first."; d.put("access", access); if (!access) Hands.ask(Need.MEDIA)
    if (pkg == null) L += "Player: none known yet (nothing has played through Pip, and no music app answers play-from-search)." else {
      val pi = runCatching { c.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
      L += "Player: ${Acts.label(pkg)} ($pkg), version ${pi?.versionName ?: "unknown"}${pi?.let { " (build ${it.longVersionCode})" } ?: ""}."; d.put("player", pkg).put("version", pi?.versionName ?: JSONObject.NULL)
      val m = all.firstOrNull { it.packageName == pkg }
      if (m == null) L += "Session: not running, so there is nothing to read; the next play request shows how it wakes (media service, media button, then opening it)."
      else { val st = m.playbackState; val acts = st?.actions ?: 0L
        L += "Session: running, ${stateName(st?.state)}."
        L += "Standard actions it publishes: ${Modes.actionNames(acts).joinToString(", ").ifEmpty { "none" }}. Play from link: ${if (acts and Plan.FROM_URI != 0L) "listed" else "not listed"}, from media id: ${if (acts and Plan.FROM_ID != 0L) "listed" else "not listed"}, from search: ${if (acts and Plan.FROM_SEARCH != 0L) "listed" else "not listed"} (a player may still handle what it doesn't list)."
        val ca = custom(m); L += "Custom actions: ${if (ca.isEmpty()) "none" else ca.joinToString("; ") { "${it.action} (\"${it.name}\")" }}."
        val sh = Modes.choose(ca.map { it.action to it.name.toString() }, "shuffle", true).second; val rp = Modes.choose(ca.map { it.action to it.name.toString() }, "repeat", true).second
        L += "Shuffle: ${when (sh) { "none" -> "no button of its own"; "already" -> "its button offers only 'off', so it is on now"; "sets" -> "has an on/off button"; else -> "has a button that toggles (state not readable)" }}. Repeat: ${when (rp) { "none" -> "no button of its own"; "already" -> "its button offers only 'off', so it is on now"; "sets" -> "has an on/off button"; else -> "has a button that toggles (state not readable)" }}."
        val cm = runCatching { MediaControllerCompat(c, MediaSessionCompat.Token.fromToken(m.sessionToken)) }.getOrNull(); val sm = runCatching { cm?.shuffleMode }.getOrNull() ?: -1; val rm = runCatching { cm?.repeatMode }.getOrNull() ?: -1
        L += "Standard shuffle/repeat state readable: ${if (sm >= 0 || rm >= 0) "yes (shuffle $sm, repeat $rm)" else "no"}."
        d.put("state", stateName(st?.state)).put("actions", org.json.JSONArray(Modes.actionNames(acts))).put("custom", org.json.JSONArray(ca.map { it.action + " | " + it.name })).put("shuffle_button", sh).put("repeat_button", rp) }
      val svc = runCatching { c.packageManager.queryIntentServices(Intent(android.service.media.MediaBrowserService.SERVICE_INTERFACE).setPackage(pkg), 0).isNotEmpty() }.getOrDefault(false)
      val rcv = runCatching { c.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg), 0).isNotEmpty() }.getOrDefault(false)
      L += "Ways to wake it unseen: media service ${if (svc) "present" else "not shown to Pip"}, media button receiver ${if (rcv) "present" else "not shown to Pip"}."; d.put("media_service", svc).put("button_receiver", rcv)
      if (svc && m != null) { val k = browse(pkg, Trail()); L += "Media service test: ${if (k.first != null) "it accepts Pip." else "it refused Pip or did not answer."}"; k.second?.let { runCatching { it.disconnect() } }; d.put("service_accepts_pip", k.first != null) } }
    val t = last(); if (t == null) L += "Last play request: none yet." else { val ago = (System.currentTimeMillis() - t.at) / 60_000
      L += "Last play request (${if (ago < 1) "just now" else "$ago min ago"}, ${when (t.ok) { true -> "worked"; false -> "did not work"; null -> "unfinished" }}):" + t.s.withIndex().joinToString("") { "\n  ${it.index + 1}. ${it.value.first}: ${it.value.second}" }
      d.put("last", t.json()) }
    L += "Known music kept: ${Known.book.kept().size}."
    return Did(true, L.joinToString("\n"), d) }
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