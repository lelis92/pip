package com.arbos.pip

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** New versions of Pip himself. He looks and downloads quietly; installing waits for a tap. Android only accepts a file signed with the same key as the one installed. */
object Update {
  private const val HOME = "https://pip.arbos.workers.dev"
  class New(val code: Int, val name: String, val sha: String, val news: List<String>)
  enum class Stage { NONE, LOADING, READY, ALLOW, INSTALLING, FAILED }
  var new by mutableStateOf<New?>(null); private set
  var stage by mutableStateOf(Stage.NONE); var part by mutableFloatStateOf(0f); private set
  private val http = OkHttpClient(); private var job: Job? = null
  /** Whether to mention it in the chat; "Later" is respected until the next day. */
  private var hushed by mutableLongStateOf(0L)
  val line get() = System.currentTimeMillis() > hushed && (stage == Stage.READY || stage == Stage.ALLOW || stage == Stage.INSTALLING)
  fun later() { hushed = System.currentTimeMillis() + 20 * 3_600_000L; if (stage == Stage.ALLOW) stage = Stage.READY }
  private val file get() = File(Store.dir("update"), "pip.apk")

  fun check(now: Boolean = false, done: (Boolean) -> Unit = {}) { val t = System.currentTimeMillis(); if (job?.isActive == true || stage == Stage.INSTALLING ) return
    if (!now && t - Store.prefs.getLong("looked", 0) < 4 * 3_600_000L && new == null && !file.exists()) return
    job = Brain.scope.launch { val n = withContext(Dispatchers.IO) { runCatching { http.newCall(Request.Builder().url("$HOME/app.json").build()).execute().use { r -> if (!r.isSuccessful) error("no list"); val o = JSONObject(r.body.string()); val a = o.getJSONArray("news"); New(o.getInt("code"), o.getString("name"), o.getString("sha256"), List(a.length()) { a.getString(it) }) } }.getOrNull() }
      if (n == null) return@launch done(false); Store.prefs.edit().putLong("looked", t).apply()
      if (n.code <= BuildConfig.VERSION_CODE) { file.delete(); new = null; stage = Stage.NONE; return@launch done(true) }
      new = n; stage = Stage.LOADING; part = 0f; val ok = withContext(Dispatchers.IO) { runCatching { good(file, n.sha) || fetch(n) }.getOrDefault(false) }; stage = if (ok) Stage.READY else Stage.FAILED; done(true) } }
  private fun good(f: File, sha: String): Boolean { if (!f.exists()) return false; val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { s -> val b = ByteArray(65536); while (true) { val k = s.read(b); if (k < 0) break; d.update(b, 0, k) } }; return d.digest().joinToString("") { "%02x".format(it) } == sha }
  private fun fetch(n: New): Boolean { val tmp = File(file.path + ".part"); http.newCall(Request.Builder().url("$HOME/pip.apk?v=${n.code}").build()).execute().use { r -> if (!r.isSuccessful) return false; val all = r.body.contentLength(); var got = 0L
      r.body.byteStream().use { s -> tmp.outputStream().use { o -> val b = ByteArray(65536); while (true) { val k = s.read(b); if (k < 0) break; o.write(b, 0, k); got += k; if (all > 0) part = got / all.toFloat() } } } }
    if (!good(tmp, n.sha)) { tmp.delete(); return false }; return tmp.renameTo(file) }

  /** Android asks once whether Pip may install apps. After that, updates need no more questions. */
  fun install(c: Context) { val pm = c.packageManager; if (stage == Stage.INSTALLING || !file.exists()) return
    if (!pm.canRequestPackageInstalls()) { if (stage != Stage.ALLOW) { stage = Stage.ALLOW; return }; Store.prefs.edit().putBoolean("install", true).commit(); c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))); return }
    stage = Stage.INSTALLING; Store.prefs.edit().remove("install").commit()
    Brain.scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { val pi = pm.packageInstaller; val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName); setSize(file.length()); setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
        pi.openSession(pi.createSession(p)).use { s -> s.openWrite("pip", 0, file.length()).use { o -> file.inputStream().use { it.copyTo(o) }; s.fsync(o) }
          s.commit(PendingIntent.getBroadcast(Store.app, 7, Intent(Store.app, Updated::class.java).setAction("install"), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender) } }.onFailure { android.util.Log.w("Pip", "update", it) }.isSuccess }
      if (!ok) stage = Stage.FAILED } }
  /** Back from the settings page: carry on where he was asked to wait. */
  fun resume(c: Context) { if (Store.prefs.getBoolean("install", false)) { if (c.packageManager.canRequestPackageInstalls() && file.exists()) { stage = Stage.READY; install(c) } else Store.prefs.edit().remove("install").apply() } }
  fun cleared() { file.delete() }
}
class Updated : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { when (i.action) {
    "install" -> when (val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -99)) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
      PackageInstaller.STATUS_SUCCESS -> {}
      PackageInstaller.STATUS_FAILURE_ABORTED -> Update.stage = Update.Stage.READY
      else -> { android.util.Log.w("Pip", "update refused $s ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"); Update.stage = Update.Stage.FAILED } }
    Intent.ACTION_MY_PACKAGE_REPLACED -> { Update.cleared(); Store.prefs.edit().putBoolean("fresh", true).commit(); Bells.plan(); Looks.plan(); Widget.refresh(); Notes.back()
      runCatching { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> { Bells.plan(); Widget.refresh(); Looks.plan() } } }
}
