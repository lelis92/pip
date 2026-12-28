package com.arbos.pip

import android.content.Context
import android.security.keystore.*
import org.json.*
import java.io.File
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

data class Option(val label: String, val value: String)
data class Ask(val ref: String, val approval: Boolean, val options: List<Option>, val many: Boolean)
data class Msg(val id: String, val mine: Boolean, val text: String, val at: Long = System.currentTimeMillis(), val file: String? = null, val name: String? = null, val mime: String? = null, val ask: Ask? = null, val done: String? = null, val card: CardData? = null, val ticks: List<Boolean>? = null, val mood: String? = null, val print: String? = null, val secs: Int = 0, val links: List<Source>? = null) {
  /** Something he was told aloud. print is the shape of the voice, one digit per bar. */
  val voice get() = mine && (print != null || name == "voice.ogg")
  val open get() = done == null && (ask != null || card?.waits == true) }
class Device(val secret: ByteArray, val relay: String, val host: String)
/** A web page an answer used, shown as a small link under it. Only the title and the address are kept, never the page. */
data class Source(val title: String, val url: String)

/** Everything kept on the phone. The pairing secret is wrapped by a key that cannot leave the phone's keystore. */
object Store {
  lateinit var app: Context
  val prefs get() = app.getSharedPreferences("pip", 0)!!
  private val key: SecretKey get() { val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return ks.getKey("pip", null) as SecretKey? ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run { init(KeyGenParameterSpec.Builder("pip", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()); generateKey() } }
  private var dev: Device? = null; private var read = false
  var device: Device?
    get() { if (!read) { read = true; dev = prefs.getString("device", null)?.let { s -> runCatching { val r = Seal.unb64(s); val o = JSONObject(String(Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, r, 0, 12)); doFinal(r, 12, r.size - 12) })); Device(Seal.unb64(o.getString("s")), o.getString("r"), o.getString("h")) }.getOrNull() } }; return dev }
    set(d) { read = true; dev = d; if (d == null) prefs.edit().remove("device").apply() else Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key)
      prefs.edit().putString("device", Seal.b64(iv + doFinal(JSONObject().put("s", Seal.b64(d.secret)).put("r", d.relay).put("h", d.host).toString().toByteArray()))).apply() } }

  /** Service account credentials use the same non-exportable wrapping key as pairing. */
  var ownAccount: String?
    get() = prefs.getString("ownAccount", null)?.let { s -> runCatching { val r = Seal.unb64(s); String(Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, r, 0, 12)); doFinal(r, 12, r.size - 12) }) }.getOrNull() }
    set(value) { if (value == null) prefs.edit().remove("ownAccount").apply() else Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key); prefs.edit().putString("ownAccount", Seal.b64(iv + doFinal(value.toByteArray()))).apply() } }
  private val seen by lazy { LinkedHashSet((prefs.getString("seen", "") ?: "").split(" ").filter { it.isNotEmpty() }) }
  fun fresh(id: String) = id !in seen
  fun saw(id: String) { seen.add(id); while (seen.size > 500) seen.remove(seen.first()); prefs.edit().putString("seen", seen.joinToString(" ")).apply() }

  /** Each way of thinking keeps its own chat: the agent's in log.json, as it always was, Just Pip's in own-log.json. */
  val ownChat get() = BuildConfig.OWN_MIND && prefs.getString("mindWay", "agent") == "own"
  private val logFile get() = File(app.filesDir, if (ownChat) "own-log.json" else "log.json")
  fun dropOwnChat() { File(app.filesDir, "own-log.json").delete() }
  fun save(log: List<Msg>) { val a = JSONArray(); log.takeLast(400).forEach { m -> a.put(JSONObject().put("i", m.id).put("m", m.mine).put("t", m.text).put("a", m.at).putOpt("f", m.file).putOpt("n", m.name).putOpt("y", m.mime).putOpt("d", m.done).putOpt("e", m.mood).putOpt("w", m.print).put("l", m.secs).putOpt("c", m.card?.raw).putOpt("k", m.ticks?.let { JSONArray(it) }).putOpt("s", m.links?.let { l -> JSONArray(l.map { JSONArray(listOf(it.title, it.url)) }) })
      .putOpt("q", m.ask?.let { q -> JSONObject().put("r", q.ref).put("p", q.approval).put("m", q.many).put("o", JSONArray(q.options.map { JSONArray(listOf(it.label, it.value)) })) })) }
    val to = logFile; val t = File(app.filesDir, to.nameWithoutExtension + ".tmp"); t.writeText(a.toString()); t.renameTo(to) }
  fun load(): List<Msg> = runCatching { val a = JSONArray(logFile.readText()); List(a.length()) { a.getJSONObject(it) }.map { o -> fun s(k: String) = if (o.has(k)) o.getString(k) else null
    Msg(o.getString("i"), o.getBoolean("m"), o.getString("t"), o.getLong("a"), s("f"), s("n"), s("y"), o.optJSONObject("q")?.let { q -> val p = q.getJSONArray("o"); Ask(q.getString("r"), q.getBoolean("p"), List(p.length()) { i -> p.getJSONArray(i).run { Option(getString(0), getString(1)) } }, q.getBoolean("m")) }, s("d"), o.optJSONObject("c")?.let(::CardData), o.optJSONArray("k")?.let { a -> List(a.length()) { i -> a.getBoolean(i) } }, s("e"), s("w"), o.optInt("l"), o.optJSONArray("s")?.let { a -> List(a.length()) { i -> a.getJSONArray(i).run { Source(getString(0), getString(1)) } }.filter { it.url.startsWith("https://") } }) } }.getOrDefault(emptyList())
  fun dir(n: String) = File(app.filesDir, n).apply { mkdirs() }
  fun wipe() { device = null; seen.clear(); prefs.edit().remove("seen").remove("told").remove("name").apply(); File(app.filesDir, "log.json").delete(); Heart.wipe(); listOf("out", "in", "files").forEach { dir(it).deleteRecursively() } }
}
