package com.arbos.pip

import android.os.Build
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.*
import java.util.concurrent.TimeUnit

/** Sends what is waiting, for short visits from outside the app. */
fun CoroutineScope.launchDrain(then: () -> Unit) = launch { try { withTimeoutOrNull(8000) { runCatching { Link.drain() } } } finally { then() } }

/** The line to the agent. A socket while the app is open; short visits to the relay otherwise. Outgoing messages wait on disk until the relay has them. */
object Link {
  private val http = OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()
  private val quick = http.newBuilder().callTimeout(30, TimeUnit.SECONDS).build()
  private val hasty = http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build()
  private val JSON = "application/json".toMediaType()
  private var ws: WebSocket? = null; private var wanted = false; private var tries = 0; private var again: Job? = null
  private var ch: Channel? = null; private fun channel(d: Device) = ch ?: Channel(d.secret).also { ch = it }

  class Refused : IOException("refused")
  private fun call(relay: String, c: Channel, act: String, b: JSONObject = JSONObject(), ack: Long = 0, by: OkHttpClient = quick): JSONObject =
    by.newCall(Request.Builder().url("$relay/v1/${c.room}/$act?role=phone&ack=$ack").header("authorization", "Bearer ${c.token}").post(b.toString().toRequestBody(JSON)).build()).execute().use { r ->
      if (r.code == 403) throw Refused(); if (!r.isSuccessful) throw IOException("relay ${r.code}"); JSONObject(r.body.string()) }

  // ---- pairing
  suspend fun pair(secret: ByteArray, relay: String): Device = withContext(Dispatchers.IO) {
    val door = Channel(secret); val mine = Seal.pair(); val id = Seal.id()
    call(relay, door, "put", JSONObject().put("id", id).put("c", door.seal(id, JSONObject().put("k", "hello").put("key", Seal.public(mine)).put("phone", "${Build.MANUFACTURER} ${Build.MODEL}"))))
    withTimeout(90_000) { while (true) { val a = call(relay, door, "pull").getJSONArray("items")
      for (i in 0 until a.length()) { val m = a.getJSONObject(i); val o = runCatching { door.open(m.getString("id"), m.getString("c")) }.getOrNull() ?: continue
        if (o.optString("k") == "welcome") return@withTimeout Device(Seal.agree(mine, o.getString("key"), secret), relay, o.optString("host", "your computer")) }
      delay(1200) }; @Suppress("UNREACHABLE_CODE") error("") } }

  // ---- open line
  fun open() { if (Minds.isOwn) return; wanted = true; dial() }
  fun close() { wanted = false; again?.cancel(); ws?.run { send("""{"t":"fg","on":false}"""); close(1000, null) }; ws = null }
  private fun dial() { val d = Store.device ?: return; if (ws != null) return; val c = channel(d)
    ws = http.newWebSocket(Request.Builder().url("${d.relay}/v1/${c.room}?role=phone").header("authorization", "Bearer ${c.token}").build(), object : WebSocketListener() {
      private fun ui(w: WebSocket, f: () -> Unit) { Brain.scope.launch(Dispatchers.Main) { if (ws === w) f() } }
      override fun onOpen(w: WebSocket, r: Response) = ui(w) { tries = 0; Brain.linked = true; w.send("""{"t":"fg","on":true}"""); token?.let { w.send(JSONObject().put("t", "fcm").put("token", it).toString()) }; if (Store.prefs.getInt("told", 0) != BuildConfig.VERSION_CODE) { send(JSONObject().put("k", "app").put("v", BuildConfig.VERSION_CODE)); Store.prefs.edit().putInt("told", BuildConfig.VERSION_CODE).apply() }; flush() }
      override fun onMessage(w: WebSocket, text: String) = ui(w) { frame(w, JSONObject(text)) }
      override fun onClosed(w: WebSocket, code: Int, reason: String) = ui(w) { lost(null) }
      override fun onClosing(w: WebSocket, code: Int, reason: String) { w.close(1000, null) }
      override fun onFailure(w: WebSocket, t: Throwable, r: Response?) { val code = r?.code; ui(w) { lost(code) } } }) }
  private fun lost(code: Int?) { ws = null; Brain.linked = false; Brain.peer(false); if (!wanted) return
    if (code == 403) return Brain.cutOff()
    again?.cancel(); again = Brain.scope.launch { delay((1000L shl tries.coerceAtMost(5)) + (0..500).random()); tries++; dial() } }
  private fun frame(w: WebSocket, m: JSONObject) { val c = ch ?: return
    when (m.optString("t")) {
      "msg" -> { take(m.getString("id"), m.getString("c")); w.send(JSONObject().put("t", "ack").put("n", m.getLong("n")).toString()) }
      "live" -> runCatching { c.open("live", m.getString("c")) }.getOrNull()?.let { Brain.take("live", it) }
      "peer" -> Brain.peer(m.getBoolean("on"), m.optLong("seen"))
      "gone" -> Brain.cutOff() } }
  /** Main thread only. Repeats are normal: a message can come by push and again by socket. */
  private fun take(id: String, c: String) { if (!Store.fresh(id)) return
    runCatching { ch!!.open(id, c) }.onSuccess { o -> runCatching { Brain.take(id, o) }.onFailure { android.util.Log.w("Pip", "message not understood", it) } }; Store.saw(id) }

  /** One visit to the relay, for pushes and the regular check. */
  suspend fun visit(id: String? = null, c: String? = null) { if (Minds.isOwn) return; val d = Store.device ?: return; val k = channel(d)
    try { var ack = 0L; while (true) { val a = withContext(Dispatchers.IO) { call(d.relay, k, "pull", ack = ack, by = if (id != null) hasty else quick) }.getJSONArray("items"); if (a.length() == 0) break
      withContext(Dispatchers.Main) { for (i in 0 until a.length()) { val m = a.getJSONObject(i); take(m.getString("id"), m.getString("c")); ack = m.getLong("n") } } }
      drain() }
    catch (e: IOException) { if (id != null) { if (c != null) withContext(Dispatchers.Main) { if (whole(id, c)) take(id, c) }; soon() } } }
  /** A picture travels in pieces ahead of its message; without them the message has to wait for the next visit. */
  private fun whole(id: String, c: String) = runCatching { ch!!.open(id, c).optJSONObject("media")?.has("f") != true }.getOrDefault(false)
  /** The line failed during a push: come back as soon as there is a network, not at the next regular check. */
  private fun soon() { val a = Store.app; a.getSystemService(android.app.job.JobScheduler::class.java).schedule(android.app.job.JobInfo.Builder(2, android.content.ComponentName(a, Check::class.java)).setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(5000).build()) }

  // ---- outgoing
  private var seq = 0; private var pump: Job? = null
  fun send(b: JSONObject, id: String = Seal.id()) { if (Minds.isOwn) return; val n = "%013d%04d-%s".format(System.currentTimeMillis(), seq++ % 10000, id); File(Store.dir("out"), "$n.tmp").apply { writeText(b.toString()); renameTo(File(parentFile, n)) }; flush() }
  fun flush() { if (pump?.isActive != true) pump = Brain.scope.launch { var wait = 2000L
    while (true) { try { drain(); break } catch (e: Refused) { break } catch (e: IOException) { delay(wait); wait = (wait * 2).coerceAtMost(60_000) } } } }
  private val gate = kotlinx.coroutines.sync.Mutex()
  suspend fun drain() = withContext(Dispatchers.IO) { if (Minds.isOwn) return@withContext; gate.lock(); try { val d = Store.device ?: return@withContext; val k = channel(d)
    while (true) { val f = Store.dir("out").listFiles { x -> !x.name.endsWith(".tmp") }?.minByOrNull { it.name } ?: break; val id = f.name.substringAfter('-')
      // a file half written when the process died is dropped, not a crash on every start
      val body = runCatching { JSONObject(f.readText()) }.getOrNull() ?: run { f.delete(); null } ?: continue
      val r = call(d.relay, k, "put", JSONObject().put("id", id).put("c", k.seal(id, body))); if (r.optString("t") == "no" && r.optString("why") == "full") throw IOException("full"); f.delete() } } finally { gate.unlock() } }
  /** Files go in pieces small enough for one envelope. */
  fun sendFile(f: File, name: String, mime: String): JSONObject { val id = Seal.id(); val size = 330_000; val n = maxOf(1, ((f.length() + size - 1) / size).toInt())
    f.inputStream().use { s -> val buf = ByteArray(size); for (i in 0 until n) { var k = 0; while (k < size) { val r = s.read(buf, k, size - k); if (r < 0) break; k += r }
      send(JSONObject().put("k", "part").put("f", id).put("i", i).put("n", n).put("b", android.util.Base64.encodeToString(buf, 0, k, android.util.Base64.NO_WRAP))) } }
    return JSONObject().put("f", id).put("n", n).put("name", name).put("mime", mime) }

  var token: String? = null; set(v) { field = v; if (v != null) ws?.send(JSONObject().put("t", "fcm").put("token", v).toString()) }
  private fun retire(d: Device) {
    val old = ws
    if (old != null && Brain.linked && old.send("""{"t":"close"}""")) return
    val c = Channel(d.secret)
    http.newWebSocket(Request.Builder().url("${d.relay}/v1/${c.room}?role=phone").header("authorization", "Bearer ${c.token}").build(), object : WebSocketListener() {
      override fun onOpen(w: WebSocket, r: Response) { w.send("""{"t":"close"}"""); w.close(1000, null) }
      override fun onClosing(w: WebSocket, code: Int, reason: String) { w.close(1000, null) }
    }).also { w -> Brain.scope.launch { delay(12_000); w.cancel() } }
  }
  fun adopt(d: Device) { Store.device?.takeUnless { it.secret.contentEquals(d.secret) && it.relay == d.relay }?.let(::retire); close(); pump?.cancel(); pump = null; ch = null; Store.device = d; Store.dir("out").listFiles()?.forEach { it.delete() }; Store.prefs.edit().remove("told").remove("name").apply(); Store.save(Brain.log); Brain.newComputer(); Brain.tellPrefs(); open() }
  /** Tells the relay to erase the room; the agent forgets the phone when it hears. */
  fun part() { ws?.send("""{"t":"close"}"""); wanted = false; again?.cancel(); ws?.close(1000, null); ws = null; ch = null; Store.wipe() }
}
