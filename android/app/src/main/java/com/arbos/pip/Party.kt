package com.arbos.pip

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.media.session.MediaController
import android.media.MediaMetadata
import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

/**
 * A little party. When real music plays on this phone and he is in view, he notices, perks up and dances,
 * and the lights around him become a small dance floor. Out of view nothing of this runs.
 *
 * The beat: when Android lets him read the level of the phone's own output (a Visualizer on the output mix,
 * which needs the microphone permission he may already hold but never opens the microphone), the level
 * steers how much he moves and its peaks nudge the beat. Otherwise every song gets its own steady made-up
 * tempo, the same each time for the same song. Nothing he says claims that he hears the beat.
 *
 * Safety: brightness only ever changes by easing and movement. No light area larger than a single light
 * changes faster than about one reversal a second; the beat shows as movement, not as flashing.
 */
object Party {
  // ---- the setting
  private val pref = mutableStateOf<Boolean?>(null)
  var wanted: Boolean
    get() = pref.value ?: Store.prefs.getBoolean("dance", true).also { pref.value = it }
    set(v) { pref.value = v; Store.prefs.edit().putBoolean("dance", v).apply() }

  private enum class Phase { OFF, NOTICE, DANCE, END }
  private var phase = Phase.OFF; private var phaseAt = 0L; private var seenAt = 0L; private var last = 0L
  /** Whether a party is going on; then he does not doze off or wander into a pastime of his own. */
  val on get() = phase != Phase.OFF
  /** Beats since the dance began while he dances (the den's body dances on them), else -1. */
  fun danceBeat(): Float = if (phase == Phase.DANCE && mix > .05f) (beat(SystemClock.uptimeMillis()) - start).coerceAtLeast(0f) else -1f

  // ---- the song
  private var sig = ""; private var seed = 0; private var beatMs = 500f; private var slow = false; private var offset = 0f; private var pos = 0L
  private var mineSig: String? = null; private var proud = false; private var okFor: String? = null; private var checkedAt = 0L; private var checkedKey = ""; private var lastParty = -999_999L
  /** He put this song on himself, through his hands. */
  fun mine(s: String?) { mineSig = s }

  // ---- the dance
  private var start = 0f; private var opening = false; private var lively = -99; private var amp = 0f; var mix = 0f; private set
  private var bloomAt = -99f; private var tapAt = -99_999L; private var tapKind = 0; private var lastQ = -1; private var lastMove = -1; private var move = 0; private var before = 0
  private val field = FloatArray(COLS * ROWS)
  /** How much of a card's picture shows in his lights right now: the party steps aside for it. */
  var art = 0f

  private fun frac(x: Float) = x - floor(x)
  private fun sm(a: Float, b: Float, x: Float): Float { val k = ((x - a) / (b - a)).coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
  private fun mixHash(a: Int, b: Int): Int { var h = a * 0x27d4eb2d xor b * 0x165667b1; h = h xor (h ushr 15); h *= 0x2c1b3c6d; h = h xor (h ushr 12); return h }
  private fun rnd(a: Int, b: Int) = (mixHash(a, b) ushr 8) / 16777216f
  private val PIf = PI.toFloat()

  // ---- is it really music?
  private val talk = listOf("podcast", "episode", "chapter", "audiobook", "audio book", "hörbuch", "hoerbuch", "lydbog", "kapitel", "afsnit", "folge ", "épisode", "capítulo", "news")
  /** Only music: not podcasts, audiobooks, videos, calls or directions. When the player does not say enough, he does not dance. */
  fun musical(p: Playing?): Boolean { if (p == null || !p.on) return false
    val c: MediaController = Tunes.session?.takeIf { it.packageName == p.pkg } ?: return false
    val info = runCatching { c.playbackInfo }.getOrNull() ?: return false
    if (info.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) return false   // playing on a speaker elsewhere
    val a = info.audioAttributes; if (a.usage != AudioAttributes.USAGE_MEDIA) return false
    if (a.contentType == AudioAttributes.CONTENT_TYPE_SPEECH || a.contentType == AudioAttributes.CONTENT_TYPE_MOVIE || a.contentType == AudioAttributes.CONTENT_TYPE_SONIFICATION) return false
    val am = Store.app.getSystemService(AudioManager::class.java)
    if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE) return false
    val genre = runCatching { c.metadata?.getString(MediaMetadata.METADATA_KEY_GENRE) }.getOrNull().orEmpty()
    val words = "${p.title} ${p.album} ${p.artist} $genre ".lowercase(); if (talk.any { words.contains(it) }) return false
    val cat = runCatching { Store.app.packageManager.getApplicationInfo(p.pkg, 0).category }.getOrDefault(ApplicationInfo.CATEGORY_UNDEFINED)
    if (cat != ApplicationInfo.CATEGORY_AUDIO && cat != ApplicationInfo.CATEGORY_UNDEFINED) return false   // video, news, social and the like
    if (p.length > 20 * 60_000L) return false   // a long piece is more often talk than a song
    // what the phone is really playing right now, as far as Android shows it to any app
    val live = runCatching { am.activePlaybackConfigurations.map { it.audioAttributes } }.getOrDefault(emptyList()).filter { it.usage == AudioAttributes.USAGE_MEDIA }
    if (live.any { it.contentType == AudioAttributes.CONTENT_TYPE_SPEECH || it.contentType == AudioAttributes.CONTENT_TYPE_MOVIE }) return false
    if (a.contentType == AudioAttributes.CONTENT_TYPE_MUSIC || live.any { it.contentType == AudioAttributes.CONTENT_TYPE_MUSIC }) return true
    // the player says nothing about what it plays: only a song by someone, of song length, from a music app
    return cat == ApplicationInfo.CATEGORY_AUDIO && p.artist.isNotEmpty() && p.length in 40_000L..12 * 60_000L }

  private fun allowed() = wanted && Brain.front && Play.on == null && !Meet.on && !Welcome.active

  /** Once a frame, from his face. */
  fun step() { val now = SystemClock.uptimeMillis(); val dt = ((now - last) / 1000f).coerceIn(0f, .1f); last = now
    // away from view for a while: whatever was going on is over, and he notices afresh
    if (now - seenAt > 3000 && phase != Phase.OFF) { phase = Phase.OFF; mix = 0f; amp = 0f }
    seenAt = now
    val p = Tunes.now
    val key = "${p?.sig}|${p?.on}"
    if (now - checkedAt > 1000 || key != checkedKey) { checkedAt = now; checkedKey = key; okFor = if (allowed() && musical(p)) p!!.sig else null }
    val music = allowed() && p != null && p.on && p.sig == okFor
    if (p != null) pos = p.at()
    when {
      music && phase == Phase.OFF -> begin(p!!, now)
      music && phase == Phase.END -> { phase = Phase.DANCE; phaseAt = now; if (p!!.sig != sig) song(p, now) }
      music && p!!.sig != sig -> song(p, now)
      !music && (phase == Phase.NOTICE || phase == Phase.DANCE) -> { phase = Phase.END; phaseAt = now; Level.close() }
      phase == Phase.END && now - phaseAt > 2600 -> finish()
    }
    if (phase == Phase.NOTICE && now - phaseAt > (if (opening) 1500 else 700)) { phase = Phase.DANCE; phaseAt = now; start = ceil(beat(now)); lastQ = -1 }
    if (phase == Phase.OFF) { mix = 0f; return }
    // the player often says it plays before his hands have finished asking: he learns that it was his pick a moment later
    if (!proud && mineSig == sig) proud = true
    if (music && Brain.mood == Mood.SLEEP) Brain.settle()
    // the ear, when there is one
    if (music && !Brain.calm) Level.open(sig); Level.listen(now, ::heard)
    // how much of the party shows: anything else he has to do takes over at once
    val free = Brain.mood == Mood.IDLE && Brain.ask == null && art < .05f
    val q = phrase(now)
    val want = if (!free || Brain.calm) 0f else when (phase) { Phase.NOTICE -> .5f; Phase.DANCE -> 1f; else -> 0f }
    mix += (want - mix) * (1 - exp(-dt * (if (want < mix && !free) 9f else 1.6f)))
    val loud = if (Level.hearing) .78f + .4f * Level.level else 1f
    val ampT = when { phase != Phase.DANCE -> 0f; opening && q < 2 || q - lively in 0..1 -> 1f; else -> .62f } * loud
    amp += (ampT - amp) * (1 - exp(-dt * 1.4f))
    if (free) { val st = status(); if (st != null && Brain.status != st) Brain.status = st }
    if (mix > .01f) paint(beat(now), now / 1000f) }

  private fun begin(p: Playing, now: Long) { song(p, now); phase = Phase.NOTICE; phaseAt = now
    proud = mineSig == p.sig; opening = now - lastParty > 120_000 || proud; if (opening) bloomAt = now / 1000f + .8f
    if (!Brain.calm && Brain.mood == Mood.IDLE) Sound.play(if (proud) R.raw.sig_glad else R.raw.sig_look, .55f, 1.15f) }
  /** A new song: its own tempo, and a livelier moment to greet it. */
  private fun song(p: Playing, now: Long) { val fresh = sig.isNotEmpty() && sig != p.sig; sig = p.sig; seed = p.sig.hashCode()
    val r = rnd(seed, 7); slow = r < .15f
    val bpm = if (slow) 72f + 12f * rnd(seed, 3) else 92f + 28f * rnd(seed, 5); beatMs = 60_000f / bpm; offset = 0f; Level.reset()
    if (mineSig != null && mineSig != p.sig && phase == Phase.OFF) mineSig = null
    proud = mineSig == p.sig
    if (fresh && phase == Phase.DANCE) { lively = phrase(now) + 1; bloomAt = now / 1000f + 1f } }
  private fun finish() { phase = Phase.OFF; lastParty = SystemClock.uptimeMillis(); mix = 0f; amp = 0f; Level.close(); if (Brain.mood == Mood.IDLE) Brain.settle() }

  private fun beat(now: Long): Float { val p = Tunes.now; val at = if (p != null && p.sig == sig) p.at() else pos; return (at + offset + (now - SystemClock.uptimeMillis())) / beatMs }
  private fun phrase(now: Long) = if (phase == Phase.DANCE) floor((beat(now) - start) / 8f).toInt() else -1

  private fun status(): String? { val t = Tunes.now?.title.orEmpty()
    return when (phase) {
      Phase.NOTICE -> if (proud) "I put this one on!" else "Ooh, music!"
      Phase.DANCE -> if (Brain.calm) (if (t.isEmpty()) "Swaying along" else "Swaying to $t") else if (proud) (if (t.isEmpty()) "Dancing to my pick" else "Dancing to my pick, $t") else if (t.isEmpty()) "Dancing" else "Dancing to $t"
      Phase.END -> "That was nice"
      else -> null } }

  /** Heard a peak in the phone's sound: let the beat lean toward it. */
  private fun heard(at: Long, interval: Float?) { if (interval != null) { beatMs += (interval - beatMs) * .2f; slow = beatMs > 690f }
    val b = beat(at); val e = (b - round(b)) * beatMs; if (abs(e) < beatMs * .25f) offset -= e * .15f }

  // ---- a touch while he dances
  /** True when he took the touch as part of the dance. */
  fun tap(x: Float, y: Float): Boolean { if (phase != Phase.DANCE || mix < .5f || Brain.calm) return false
    val now = SystemClock.uptimeMillis(); if (now - tapAt < 900) return true
    tapAt = now; tapKind = (tapKind + 1) % 3; Heart.felt(j = .015f, p = .03f)
    Sound.play(when (tapKind) { 0 -> R.raw.sig_wow; 1 -> R.raw.sig_glad; else -> R.raw.sig_wink }, .6f, 1.1f); return true }

  // ---- his face
  /** The face while he dances, or null when he is not dancing. */
  fun pose(): Pose? { if (phase == Phase.OFF || Brain.mood != Mood.IDLE || art > .05f) return null
    val now = SystemClock.uptimeMillis(); val s = (now - phaseAt) / 1000f
    if (Brain.calm) { val w = sin(2 * PIf * now / 6000f); val e = if (phase == Phase.END) 1 - sm(0f, 2f, s) else if (phase == Phase.NOTICE) sm(0f, 1.5f, s) else 1f
      return Pose(mw = 4.3f, curve = 1.9f, joy = .3f * e, x = 1.2f * w * e, tilt = .035f * w * e, lx = -.8f * w * e) }
    if (phase == Phase.NOTICE) { val k = s / (if (opening) 1.5f else .7f)
      val perk = Pose(ly = -1.4f, hL = 4.2f, hR = 4.2f, w = 2.6f, mw = 1.8f, curve = .3f, open = .8f, brow = 1f, bL = 1.1f, bR = 1.1f, y = -.6f)
      val glad = Pose(joy = if (proud) 1f else .6f, mw = 5f, curve = 2.3f, open = .5f, y = if (proud) -.8f else -.3f, tilt = .07f * sin(s * 2 * PIf * 2.2f) * (1 - k))
      return perk.toward(glad, sm(.35f, 1f, k)) }
    val lead = 110L
    val b = beat(now + lead) - start; val q = floor(b / 8f).toInt(); val bl = b - q * 8f
    if (q != lastQ) { before = move; move = choose(q); lastQ = q }
    var f = dance(move, bl, amp); if (bl < 1f && q > 0) f = dance(before, bl + 8f, amp).toward(f, sm(0f, 1f, bl))
    if (proud) f = f.copy(ly = f.ly - .5f, joy = min(1f, f.joy + .2f))
    // a touch
    val tq = (now - tapAt) / 1000f
    if (tq < 1.5f) { val env = sm(0f, .12f, tq) * (1 - sm(1.1f, 1.5f, tq)); f = f.toward(touched(tapKind, tq), env) }
    if (phase == Phase.END) f = f.toward(Pose(joy = .7f, mw = 4.6f, curve = 2.1f, tilt = .03f), sm(0f, 1.4f, s))
    return f }

  private fun touched(k: Int, q: Float) = when (k) {
    0 -> Pose(spin = if (q < 1f) 1f else 0f, mw = 3f, curve = 1f, open = 1f, tilt = .22f * sin(PIf * min(1f, q / 1.2f)), y = -.5f)
    1 -> Pose(joy = 1f, mw = 5.2f, curve = 2.4f, open = 1f, y = -3.2f * sin(PIf * min(1f, q / .6f)), brow = 1f, bL = 1f, bR = 1f)
    else -> Pose(hL = 3.6f, hR = .42f, mw = 4.8f, curve = 2.3f, y = 1.4f, x = -1.2f, tilt = -.1f) }

  private val GROOVE = intArrayOf(0, 1, 2, 3); private val SLOW = intArrayOf(6, 6, 7)
  private fun choose(q: Int): Int { val m = when {
      slow -> SLOW[(rnd(seed, q) * SLOW.size).toInt() % SLOW.size]
      opening && q == 0 || q == lively -> 4
      opening && q == 1 || q == lively + 1 -> 5
      q > 0 && q % 8 == 7 -> 5
      else -> { var g = GROOVE[(rnd(seed, q) * GROOVE.size).toInt() % GROOVE.size]; if (g == lastMove) g = GROOVE[(GROOVE.indexOf(g) + 1) % GROOVE.size]; g } }
    lastMove = m; return m }

  /** 1 on the beat, 0 between. */
  private fun dip(x: Float) = .5f + .5f * cos(2 * PIf * x)
  /** 0 on the beat, 1 between: a hop that lands on the beat. */
  private fun hop(x: Float) = sin(PIf * frac(x)).let { it * it }
  /** A nod: on every beat in a slow song, every other beat in a quicker one, so his eyes never jump about. */
  private fun nod(b: Float) = if (beatMs < 667f) dip(b / 2) else dip(b)
  /** A soft square wave: two beats one way, two the other. */
  private fun step2(x: Float) = tanh(3f * sin(2 * PIf * x)) / tanh(3f)
  private fun bump(b: Float, at: Float) = exp(-(b - at) * (b - at) * 6f)

  /** One move, b beats into an 8-beat phrase, e how big. Each is a short sequence of its own, so it reads as dancing. */
  private fun dance(m: Int, b: Float, e: Float): Pose = when (m) {
    // bob: nods on the beat, swaying across four beats
    0 -> Pose(joy = .5f, mw = 4.6f, curve = 2f, open = .3f * nod(b) * e, y = .9f * e * nod(b) - .3f * e, x = 2f * e * sin(PIf * b / 2), tilt = .05f * e * sin(PIf * b / 2), lx = 1.5f * e * sin(PIf * b / 2 + .6f))
    // side step: two beats left, two right, a little dip on each beat
    1 -> { val sx = step2(b / 4f); Pose(hL = 3.5f, hR = 3.5f, mw = 3.6f, curve = 1.7f, open = (.2f + .35f * nod(b)) * e, x = 3f * e * sx, tilt = .08f * e * sx, lx = -1.4f * e * sx, y = .7f * e * nod(b)) }
    // look around: left, right, left, then up, with an "oh" on the fourth beat
    2 -> { val sx = step2(b / 4f + .125f); val up = sm(5.6f, 6.2f, b) * (1 - sm(7.6f, 8f, b)); val oh = bump(b % 4f, 3f)
      Pose(lx = 4.3f * e * sx * (1 - up), ly = -2.2f * e * up, hL = 3.5f + .5f * oh, hR = 3.5f + .5f * oh, mw = 3.2f - 1.2f * oh, curve = 1.6f - oh, open = .9f * oh * e, brow = 1f, bL = .2f + .9f * oh, bR = .2f + .9f * oh, x = 1.3f * e * sx, y = .5f * e * nod(b)) }
    // wink: sways, winks left on three and right on seven
    3 -> { val wl = bump(b, 3f); val wr = bump(b, 7f); Pose(hL = 3.3f - 2.9f * wl, hR = 3.3f - 2.9f * wr, mw = 5f, curve = 2.3f, joy = .2f, x = 2.2f * e * sin(PIf * b / 2), tilt = .06f * e * sin(PIf * b / 2) + .05f * (wr - wl), y = .8f * e * nod(b)) }
    // bounce: hops between the beats and lands on them; in a fast song on every other beat
    4 -> { val h = if (beatMs < 600f) hop(b / 2) else hop(b); Pose(joy = .35f, hL = 3.3f + .7f * h, hR = 3.3f + .7f * h, w = 2.4f + .35f * (1 - h) * e, mw = 3.4f, curve = 1.6f, open = .9f * h * e, brow = h * e, bL = .9f, bR = .9f, y = -2.4f * e * h + .5f * e, tilt = .05f * e * sin(PIf * b)) }
    // spin: bounces, spins his eyes for two beats, then beams
    5 -> { val sp = sm(4f, 4.4f, b) * (1 - sm(6.1f, 6.5f, b)); val beam = sm(6.2f, 6.8f, b)
      Pose(spin = sp, joy = beam, mw = 3.2f + 2f * beam, curve = 1.4f + 1f * beam, open = (.6f * (1 - beam) + .4f * beam) * e, y = (-1.6f * (if (beatMs < 600f) hop(b / 2) else hop(b)) * (1 - sp) + .6f * nod(b) * beam) * e, tilt = .14f * e * sin(PIf * (b - 4f)) * sp) }
    // dreamy: eyes closed, a slow sway over the whole phrase
    6 -> Pose(hL = .45f, hR = .45f, w = 2.6f, mw = 3.8f, curve = 1.7f, open = .2f + .15f * dip(b / 2), x = 2.4f * e * sin(PIf * b / 4), tilt = .09f * e * sin(PIf * b / 4), y = .6f * e * dip(b / 2))
    // slow sway: soft eyes, looking up now and then
    else -> Pose(lid = .3f, joy = .4f, mw = 4.2f, curve = 2f, ly = -1.2f * sm(3f, 4f, b) * (1 - sm(6f, 7f, b)), x = 2f * e * sin(PIf * b / 4), tilt = .07f * e * sin(PIf * b / 4), y = .5f * e * dip(b / 2)) }

  // ---- the dance floor
  /** The light behind his face: his usual shimmer, or the dance floor as much as it shows. */
  fun air(i: Int, j: Int, a: Float): Float = if (mix < .01f) a else a + (field[j * COLS + i] - a) * mix

  /** Soft waves, two spots sweeping across, rolling floor tiles and a mirror ball's specks. Brightness only eases. */
  private fun paint(k: Float, s: Float) { val e = (.7f + .3f * amp)
    val x1 = 17.5f + 13f * sin(k * PIf / 8); val y1 = 6f + 3f * sin(k * PIf / 6 + 1f); val x2 = 17.5f + 13f * sin(k * PIf / 8 + PIf); val y2 = 19f + 2.5f * cos(k * PIf / 5)
    val br = (s - bloomAt).let { if (it in 0f..2.4f) it / 2.4f else -1f }; val rr = 3f + 24f * (1 - (1 - max(br, 0f)).pow(2))
    for (j in 0 until ROWS) for (i in 0 until COLS) {
      val d = hypot((i - 17.5f) / 11f, (j - 12.5f) / 8.5f); val keep = .35f + .65f * sm(.7f, 1.15f, d)
      var v = .12f + .06f * sin(i * .32f + j * .18f - k * PIf / 2)
      v += .42f * (exp(-((i - x1).pow(2) + (j - y1).pow(2)) / 18f) + exp(-((i - x2).pow(2) + (j - y2).pow(2)) / 18f))
      if (j >= ROWS - 3) { val tile = i / 3 + (j - (ROWS - 3)); v = max(v, (.14f + .44f * (.5f + .5f * sin(PIf * k / 2 - tile * PIf / 2.5f))) / keep) }
      v *= keep * e
      if (br >= 0f) { val dd = hypot(i - 17.5f, (j - 12.5f) * 1.3f); v = max(v, .38f * exp(-(dd - rr).pow(2) / 3f) * (1 - br)) }
      field[j * COLS + i] = v }
    // the mirror ball: single specks that drift sideways, each fading in and out over more than a second
    val life = 1.8f
    for (n in 0 until 14) { val u = s / life + n / 14f; val c = floor(u).toInt(); val ph = u - c
      val x = (rnd(n, c) * COLS + ph * 2.5f).toInt(); val y = (rnd(c, n + 99) * ROWS).toInt(); if (x !in 0 until COLS || y !in 0 until ROWS) continue
      val q = y * COLS + x; field[q] = max(field[q], .95f * sin(PIf * ph).pow(2) * e) } }

  /** Fewer frames while he only grooves: nothing in the groove moves fast enough to need sixty a second. */
  suspend fun pace() { if (phase == Phase.DANCE && mix > .9f && amp < .8f && SystemClock.uptimeMillis() - tapAt > 1600) delay(17) }

  // ---- the setting's line
  @Composable fun Note(s: Skin) { val a = LocalContext.current as? android.app.Activity
    val access = androidx.compose.runtime.remember(PermissionReturn.revision) { Tunes.access }
    // what the switch means is said where they agree to it
    if (wanted && !access) { BasicText("To see music, I need notification access. Only for the player, never your messages.", style = s.line()); Btn(Need.MEDIA.fix, s, Modifier.fillMaxWidth()) { a?.let { Acts.fix(it, Need.MEDIA) } } } }

  /**
   * The level of the phone's own sound, from a Visualizer on the output mix. Opened only with the microphone
   * permission already given and only while he dances in view; it reads the mixed output, never the microphone.
   * When Android gives only silence, he falls back to his own tempo for this song.
   */
  private object Level {
    private var vis: Visualizer? = null; private var deafFor = ""; private var openedAt = 0L; private var loudAt = 0L; private var failed = false
    var hearing = false; private set; var level = 0f; private set
    private var fast = 0f; private var slowAvg = 0f; private var prev = 0f; private var onsetAt = 0L; private val gaps = ArrayDeque<Float>()
    private val m = Visualizer.MeasurementPeakRms()
    fun reset() { gaps.clear(); onsetAt = 0L; hearing = false; level = 0f }
    fun open(sig: String) { if (vis != null || failed || deafFor == sig) return
      val c = Store.app; if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || c.checkSelfPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS) != PackageManager.PERMISSION_GRANTED) return
      vis = runCatching { Visualizer(0).apply { enabled = false; captureSize = Visualizer.getCaptureSizeRange()[0]; measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS; enabled = true } }.onFailure { failed = true; android.util.Log.i("Pip", "party: no visualizer ($it)") }.getOrNull()
      if (vis == null) return; openedAt = SystemClock.uptimeMillis(); loudAt = 0L; dead = sig
      // it is closed again as soon as he is out of view, the screen goes off or the music stops
      Brain.scope.launch { while (vis != null) { delay(1000); if (!Brain.front || !on || !wanted || SystemClock.uptimeMillis() - seenAt > 2000) close() } } }
    private var dead = ""
    fun close() { vis?.let { runCatching { it.enabled = false; it.release() } }; vis = null; hearing = false; level = 0f }
    fun listen(now: Long, beat: (Long, Float?) -> Unit) { val v = vis ?: return
      if (runCatching { v.getMeasurementPeakRms(m) }.getOrDefault(-1) != Visualizer.SUCCESS) return
      val db = m.mRms / 100f   // millibels to decibels, -96 is silence
      if (db > -70f) loudAt = now
      if (loudAt == 0L && now - openedAt > 5000 || loudAt > 0 && now - loudAt > 8000) { android.util.Log.i("Pip", "party: the output mix stays silent, using my own tempo"); deafFor = dead; close(); return }
      if (loudAt == 0L) return
      if (!hearing) android.util.Log.i("Pip", "party: following the phone's sound level"); hearing = true
      level += (((db + 45f) / 30f).coerceIn(0f, 1f) - level) * .08f
      val e = 10f.pow(db / 20f); fast += (e - fast) * .5f; slowAvg += (e - slowAvg) * .03f
      if (fast > slowAvg * 1.35f && fast > prev && now - onsetAt > 280) { val gap = if (onsetAt > 0) (now - onsetAt).toFloat() else 0f; onsetAt = now
        var g = gap; while (g in 1f..419f) g *= 2; while (g > 820f) g /= 2
        if (gap > 0) { gaps.addLast(g); if (gaps.size > 9) gaps.removeFirst() }
        val est = if (gaps.size >= 6) gaps.sorted()[gaps.size / 2].takeIf { md -> gaps.count { abs(it - md) < md * .12f } >= 4 } else null
        beat(now, est) }
      prev = fast }
  }
}