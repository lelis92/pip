package com.arbos.pip

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.*
import android.provider.*
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import kotlinx.coroutines.*
import java.io.File

class MainActivity : ComponentActivity() {
  companion object { var current = java.lang.ref.WeakReference<MainActivity>(null) }
  private val mic = registerForActivityResult(RequestPermission()) { Brain.status = if (it) "Now hold me and talk" else "I can't hear without the microphone" }
  private val note = registerForActivityResult(RequestPermission()) { }
  private val cal = registerForActivityResult(RequestMultiplePermissions()) { r -> if (r.values.all { it }) { Hands.need = null; Brain.feel(Mood.GLAD, 1600, "Thank you") } else Brain.status = "I'll stay out of your calendar" }
  fun askCalendar() = cal.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
  /** Called up with the phone's assistant button: straight into listening. */
  private var summoned = false
  private fun listen() { if (has(Manifest.permission.RECORD_AUDIO)) Voice.begin(this, false) else mic.launch(Manifest.permission.RECORD_AUDIO) }
  private val pick = registerForActivityResult(PickVisualMedia()) { it?.let(::swallow) }
  // Just Pip's eyes: a new photo from the camera, or a PDF or text file
  private var snapped: File? = null
  private val snap = registerForActivityResult(TakePicture()) { ok -> val f = snapped; snapped = null; if (f != null) { if (ok && f.length() > 0) swallow(androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)) { f.delete() } else f.delete() } }
  private val open = registerForActivityResult(OpenDocument()) { it?.let(::swallow) }
  private fun camera() { val f = File(Store.dir("files"), "camera-" + Seal.id() + ".jpg"); snapped = f
    try { snap.launch(androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)) } catch (_: android.content.ActivityNotFoundException) { snapped = null; Brain.feel(Mood.SHRUG, 2500, "No camera here") } }
  private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
  override fun onCreate(b: Bundle?) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Colours.appGround())); super.onCreate(b); val t = Color.TRANSPARENT; enableEdgeToEdge(SystemBarStyle.auto(t, t), SystemBarStyle.auto(t, t)); window.isNavigationBarContrastEnforced = false
    if (Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) Brain.calm = true
    volumeControlStream = android.media.AudioManager.STREAM_MUSIC; Sound.init(this); if (b == null) handle(intent)
    setContent { App(talk = { hold -> if (has(Manifest.permission.RECORD_AUDIO)) Voice.begin(this, hold) else mic.launch(Manifest.permission.RECORD_AUDIO) }, photo = { if (Minds.isOwn) Eyes.choosing = true else pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, view = ::view); PermissionHelp()
      Eyes.Chooser(camera = ::camera, photos = { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, files = { open.launch(arrayOf("application/pdf", "text/plain", "text/markdown", "text/csv")) }) } }
  override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }
  private fun handle(i: Intent) { if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) i.getStringExtra("den")?.let { DenPanel.pending = it }
    i.getStringExtra("show")?.let(Brain::look); i.getStringExtra("play")?.let(Play::open); when (i.action) {
    Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND -> summoned = true
    Intent.ACTION_VIEW -> i.dataString?.let { if (!Invite.open(it) && !Brain.invite(it)) Brain.pairing = Pairing.Failed("That isn't a Pip link. Ask your agent for a new one.") }
    Intent.ACTION_SEND -> { val u = i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java); if (u != null) { Tips.used("share"); swallow(u) } else i.getStringExtra(Intent.EXTRA_TEXT)?.let { val note = runCatching { Known.shared(it, i.getStringExtra(Intent.EXTRA_SUBJECT) ?: i.getStringExtra(Intent.EXTRA_TITLE)) }.getOrNull(); Brain.eat(Held(it.take(60), null, null, if (note != null) "$it\n$note" else it)) } } } }
  /** Copies what was shared before the other app takes back access. Big photos are made smaller. */
  private fun swallow(u: Uri, after: () -> Unit = {}) { if (u.scheme != "content") return; Brain.scope.launch { val h = withContext(Dispatchers.IO) { runCatching { val mime = contentResolver.getType(u) ?: "application/octet-stream"
      val name = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }?.substringAfterLast('/') ?: "file"; val f = File(Store.dir("files"), Seal.id())
      if (mime.startsWith("image/") && mime != "image/gif") { val bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, info, _ -> val k = maxOf(info.size.width, info.size.height) / 1800f; if (k > 1) d.setTargetSize((info.size.width / k).toInt(), (info.size.height / k).toInt()); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        f.outputStream().use { bm.compress(Bitmap.CompressFormat.JPEG, 87, it) }; Held(name.substringBeforeLast('.') + ".jpg", "image/jpeg", f, null) }
      else { contentResolver.openInputStream(u)!!.use { s -> f.outputStream().use { o -> val buf = ByteArray(65536); var n = 0L; while (true) { val k = s.read(buf); if (k < 0) break; n += k; if (n > 15_000_000) error("big"); o.write(buf, 0, k) } } }; Held(name, mime, f, null) } } }
    // too big, or not readable at all: said once, in his words, and nothing is held
    after(); h.onSuccess { Brain.eat(it) }.onFailure { e -> val key = if (e.message == "big") "big" else "broken"
      if (Minds.isOwn) { Brain.jot(Eyes.rules.said(Minds.lang ?: Rules.shared.startLanguage(), key)); Brain.feel(Mood.SHRUG, 2500) } else Brain.feel(Mood.SHRUG, 2500, if (key == "big") "Too big for me. 15 MB at most" else "I couldn't open that") } } }
  private fun view(m: Msg) { val u = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", File(m.file!!)); runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { Brain.status = "No app here opens that" } }
  private var asked = false
  override fun onResume() { super.onResume(); PermissionReturn.resume(); Brain.front = true; current = java.lang.ref.WeakReference(this); Screen.sign(false); Motion.start(this); Sound.resume(); Notes.clearAll(); if (!Minds.isOwn) Link.open(); register(); Looks.plan(); Update.resume(this); Update.check(); Brain.settle(); if (Jobs.cheering() || !Life.opening()) Brain.back(); Brain.catchUp(); Jobs.glance(); Tunes.start()
    if (summoned) { summoned = false; Brain.scope.launch { delay(450); if (Brain.front && Brain.paired && Brain.pairing == null && !Meet.on && Brain.ask == null && !Voice.on) listen() } }
    if (Brain.paired && !Welcome.active && !asked && !has(Manifest.permission.POST_NOTIFICATIONS)) { asked = true; note.launch(Manifest.permission.POST_NOTIFICATIONS) } }
  override fun onPause() { super.onPause(); Brain.front = false; Brain.away(); Voice.cancel(); Voice.hush(); Motion.stop(); Sound.pause(); if (!Hands.awake) Link.close() else if (Screen.on) Screen.touched(); Widget.refresh(); Store.prefs.edit().putBoolean("calm", Brain.calm).putBoolean("haptics", Brain.haptics).putBoolean("sounds", Brain.sounds).putBoolean("music", Brain.music).putInt("hue", Brain.hue).apply() }
}