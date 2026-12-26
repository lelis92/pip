package com.arbos.pip

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import org.json.JSONObject

/** What really happened, in plain words for the agent, and anything it can use. */
class Did(val ok: Boolean, val text: String, val data: JSONObject = JSONObject())
fun data(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> putOpt(k, v) } }

/** Something he needs from the person first, in his own words, and the button that leads there. */
enum class Need(val say: String, val fix: String) {
  CALENDAR("May I look at your calendar? Then I can tell you what's coming, and put things in it for you.", "Yes, look"),
  MEDIA("To see what's playing and steer it, I need notification access. Android’s switch covers all notifications. I only use it for the music player, never your messages.", "Open that switch"),
  SCREEN("To tap through apps for you, switch me on under Accessibility. I only touch the screen when you ask, and you can stop me any time.", "Open that switch") }

/**
 * The agent's hands on this phone. It sends {k: do, ref, act, sent, ttl, ...}; the phone does it and answers {k: did, ref, ok, text, data}
 * with what really happened. Every ability is one entry in [acts]; anything else is answered as unsupported.
 */
object Hands {
  private val acts: Map<String, suspend (JSONObject) -> Did> = mapOf(
    "open" to Acts::open, "apps" to Acts::apps, "battery" to Acts::battery, "torch" to Acts::torch, "volume" to Acts::volume,
    "alarm" to Acts::alarm, "timer" to Acts::timer, "calendar" to Connected::calendar, "music" to Tunes::act, "screen" to Screen::act, "play" to Play::act,
    "abilities" to { _ -> Connected.abilities() }) + Connected.acts()

  val names get() = acts.keys.toList()
  private val localAnswers = mutableMapOf<String, CompletableDeferred<Did>>()
  private val byRef = mutableMapOf<String, Job>()
  /** Own thinking uses the exact same dispatcher, permissions, timeouts and held yeses as an agent. */
  suspend fun local(body: JSONObject): Did {
    val ref = Seal.id(); val answer = CompletableDeferred<Did>(); localAnswers[ref] = answer
    val envelope = JSONObject(body.toString()).put("k", "do").put("ref", ref).put("sent", System.currentTimeMillis()).put("ttl", 25)
    try { take(envelope); return withTimeout(if (body.optString("act") in Connected.patient) 310_000 else 30_000) { answer.await() } }
    finally { localAnswers.remove(ref); if (!answer.isCompleted) byRef[ref]?.cancel() }
  }
  /** What he is waiting for the person to switch on. */
  var need by mutableStateOf<Need?>(null)
  /** The person pressed Stop. Nothing more is done until they next talk to him. */
  var halted = false; private set
  private var until = 0L
  /** While he works the line stays open, also with Pip out of sight, and a notice with Stop is up. */
  val awake get() = System.currentTimeMillis() < until
  private val one = Mutex(); private val jobs = mutableSetOf<Job>(); private var sleeper: Job? = null

  fun take(o: JSONObject) { val ref = o.optString("ref").filter { it.isLetterOrDigit() }.take(40); if (ref.isEmpty()) return
    val sent = o.optLong("sent"); val late = System.currentTimeMillis() - sent; val ttl = o.optLong("ttl", 25).coerceIn(5, 120) * 1000
    // a request held up on the way never acts by surprise
    if (sent == 0L || late > ttl) return answer(ref, Did(false, "Too late: this reached the phone ${late / 1000} seconds after it was sent, so I left it alone. Ask again if it is still wanted.", data("late" to true)))
    if (halted) return answer(ref, stopped())
    val f = acts[o.optString("act")] ?: return answer(ref, Did(false, "This version of Pip can't do \"${o.optString("act").take(40)}\". Updating Pip may add it.", data("unsupported" to true)))
    wake()
    // mail and calendar may wait for a held yes on their own card (up to ~3 minutes) and then Google's own question (up to 1.5):
    // they don't hold up the screen, and get longer
    val patient = o.optString("act") in Connected.patient
    val j = Brain.scope.launch(start = CoroutineStart.LAZY) { var said = false
      try { val step: suspend () -> Unit = { val d = try { if (halted) stopped() else withTimeout(if (patient) 300_000 else 25_000) { f(o) } }
          catch (e: TimeoutCancellationException) { Did(false, "It took too long on the phone, so I gave up. Nothing more will happen.") }
          catch (e: CancellationException) { throw e }
          catch (e: SecurityException) { Did(false, "Android didn't allow that on this phone.") }
          catch (e: Exception) { android.util.Log.w("Pip", "hands", e); Did(false, "Something went wrong on the phone. I can't tell whether it was done, so check before trying again.") }
        answer(ref, d); said = true }
        if (patient) step() else one.withLock { step() } }
      catch (e: CancellationException) { if (!said) answer(ref, stopped()); throw e } }
    jobs += j; byRef[ref] = j; j.invokeOnCompletion { jobs -= j; byRef.remove(ref) }; j.start() }

  private fun stopped() = Did(false, "They pressed Stop on the phone, so I stopped at once. Don't carry on; ask them what they'd like.", data("stopped" to true))
  private fun answer(ref: String, d: Did) {
    val local = localAnswers.remove(ref)
    if (local != null) local.complete(d)
    else if (!Minds.isOwn) Link.send(JSONObject().put("k", "did").put("ref", ref).put("ok", d.ok).put("text", d.text.take(15_000)).put("data", d.data))
  }

  private fun wake() { until = System.currentTimeMillis() + 90_000; Busy.show(); Link.open()
    if (sleeper?.isActive != true) sleeper = Brain.scope.launch { while (System.currentTimeMillis() < until) delay(until - System.currentTimeMillis()); rest() } }
  /** He touched another app's screen: the sign shows it. */
  fun touched() { wake(); Screen.touched() }
  private fun rest() { until = 0; Busy.hide(); Screen.sign(false); if (!Brain.front) Link.close() }
  /** Stop, at once: what runs is cancelled, the agent is told, and nothing more happens until they talk to him again. */
  fun stop() { if (halted) return; halted = true; if (Minds.isOwn) OwnMind.cancel(); jobs.toList().forEach { it.cancel() }; sleeper?.cancel(); rest()
    Link.send(JSONObject().put("k", "say").put("text", "/stop").put("feel", "")); Brain.feel(Mood.SHRUG, 2200, "Stopped") }
  fun resume() { halted = false }

  // ---- a held yes, for buttons that pay, send, post or delete
  private class Yes(val at: Long, val words: String) { var used = false }
  private val yeses = mutableListOf<Yes>()
  /** A card was answered with a held press. Its words say what the yes was for. */
  fun approve(words: String) { yeses += Yes(System.currentTimeMillis(), norm(words)); while (yeses.size > 8) yeses.removeAt(0) }
  /** A held yes from the last five minutes, not used yet, whose card names this button. One yes, one press. */
  fun allowed(button: String, title: String): Boolean { val b = norm(button); val t = norm(title); val now = System.currentTimeMillis()
    val y = yeses.lastOrNull { !it.used && now - it.at < 5 * 60_000 && (t.isEmpty() || it.words.contains(t)) && names(it.words, b) } ?: return false
    y.used = true; return true }
  private fun names(card: String, button: String): Boolean { if (button.isBlank()) return false; if (card.contains(button)) return true
    val w = button.split(' ').filter { it.length >= 3 }; return w.isNotEmpty() && w.count { card.contains(it) } * 2 >= w.size }
  fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

  // ---- asking the person
  /** Asks for a permission where they will see it: in the app, or with a notice when he is out of sight. */
  fun ask(n: Need) { need = n; if (!Brain.front) notice(n.say, openApp(Store.app)) }
  /** Shows another app. Android allows that only while Pip is in view or using the screen; otherwise a notice opens it with one tap. Null means it opened. */
  fun show(i: Intent, what: String, stayWithPip: Boolean = false): Did? {
    // Keep a music wake-up in Pip's visible task. A separate background task cannot return on newer Android.
    val host = MainActivity.current.get()?.takeIf { Brain.front && stayWithPip }
    if (host == null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else i.flags = i.flags and (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT).inv()
    if (Brain.front || Screen.on) return try { if (host != null) host.startActivityForResult(i, 908) else Store.app.startActivity(i); null } catch (e: ActivityNotFoundException) { Did(false, "Nothing on this phone can open that.", data("missing" to true)) } catch (e: SecurityException) { Did(false, "Android didn't let me open that.") }
    if (Store.app.packageManager.resolveActivity(i, 0) == null) return Did(false, "Nothing on this phone can open that.", data("missing" to true))
    notice("Tap and I'll open $what.", PendingIntent.getActivity(Store.app, i.toUri(0).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    return Did(false, "Pip was out of sight, and Android only lets an app open others while it is in view. I put up a notice instead; one tap on it opens $what. Tell them.", data("tap" to true)) }
  private fun notice(say: String, go: PendingIntent) { runCatching { Store.app.getSystemService(NotificationManager::class.java).notify(974, Notification.Builder(Store.app, CHANNEL).setSmallIcon(R.drawable.ic_note).setColor(Colours.ink()).setContentTitle("Pip").setContentText(say).setStyle(Notification.BigTextStyle().bigText(say)).setAutoCancel(true).setContentIntent(go).build()) } }
}

/** Keeps him reachable while he works on the phone, and shows that he does, with a Stop button. */
class Busy : Service() {
  override fun onBind(i: Intent?) = null
  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int { if (i?.action == "stop") { Hands.stop(); stopSelf(); return START_NOT_STICKY }
    val stop = PendingIntent.getService(this, 1, Intent(this, Busy::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    val n = Notification.Builder(this, "pip-hands").setSmallIcon(R.drawable.ic_note).setColor(Colours.ink()).setContentTitle("I'm helping on your phone").setContentText("Tap Stop and I'll stop at once.")
      .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp(this)).addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    try { startForeground(973, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) } catch (e: Exception) { stopSelf() }
    return START_NOT_STICKY }
  companion object {
    fun show() { runCatching { Store.app.startForegroundService(Intent(Store.app, Busy::class.java)) } }
    fun hide() { runCatching { Store.app.stopService(Intent(Store.app, Busy::class.java)) } } }
}