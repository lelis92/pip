package com.arbos.pip

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.*
import android.media.AudioManager
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.json.*
import java.time.*

/**
 * Writing first, for Just Pip: a few quiet looks a day, on the phone, that usually end in silence (as addon/proactive.py
 * does for agent users). What starts a look: the service's wake push at a look's time, this phone's own inexact alarm, or
 * the 15-minute safety job; all three end in one expedited job, and a look already done is never done again. The rules that
 * code can enforce are in LookRules; the words in assets/look.json. Gmail and Google Calendar are never read here: their
 * connection promises to read only when asked.
 */
object Looks {
  const val JOB = 7
  val rules by lazy { LookRules(Store.app.assets.open("look.json").bufferedReader().use { it.readText() }, Rules.shared) }
  private val lock = Mutex()
  private val prefs get() = Store.prefs
  private val zone get() = ZoneId.systemDefault()
  val on get() = BuildConfig.OWN_MIND && Minds.isOwn && Store.ownAccount != null
  private val p get() = LookRules.Prefs(Brain.reach, Brain.quiet, Brain.from, Brain.to)
  /** What happened at the last look, without any words, for the log and the tests. */
  var last = ""; private set

  // ---- what is kept: looks done, what was said first, and the last schedule the service has
  private fun done(): Set<Long> = prefs.getString("lookDone", "")!!.split(" ").mapNotNull { it.toLongOrNull() }.toSet()
  fun said(): List<LookRules.Said> = runCatching { JSONArray(prefs.getString("lookSaid", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { LookRules.Said(getLong("at"), getString("t"), getLong("s")) } } } }.getOrDefault(emptyList())
  private fun keepSaid(l: List<LookRules.Said>) { val cut = System.currentTimeMillis() - 14 * 86_400_000L
    prefs.edit().putString("lookSaid", JSONArray(l.filter { it.at > cut }.takeLast(30).map { JSONObject().put("at", it.at).put("t", it.text).put("s", it.slot) }).toString()).commit() }

  // ---- when
  private fun alarm() = PendingIntent.getBroadcast(Store.app, 7007, Intent(Store.app, LookAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  /** Bring the alarm and the service's wake times in line with the settings. Called on start, settings, switches and clock changes. */
  fun plan() { val am = Store.app.getSystemService(AlarmManager::class.java)
    if (!on) { am.cancel(alarm()); Jobs.cancelAlarms(); return }
    val next = rules.next(p, zone, Instant.now()).map { it.toEpochMilli() }
    // watches and the morning note ride on the same wordless wakes: the service keeps eight times at most
    val wakes = (next + Jobs.times()).distinct().sorted().take(8)
    // Inexact and allowed while idle: Android may delay it; the gate skips stale looks.
    next.firstOrNull()?.let { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it, alarm()) } ?: am.cancel(alarm())
    Brain.scope.launch(Dispatchers.IO) { runCatching { tell(wakes) } } }
  /** The service wakes the phone at those times with a push that carries no words. Sent only when something changed. */
  private suspend fun tell(times: List<Long>) {
    val token = Link.token ?: return; val sig = token.hashCode().toString() + ":" + times.joinToString(",")
    if (sig == prefs.getString("lookWake", "") && System.currentTimeMillis() - prefs.getLong("lookWakeAt", 0) < 12 * 3_600_000L) return
    try { OwnMind.service.wake(token, times) } catch (e: ThinkingService.Failure) { if (e.reason != "push_unavailable") throw e }
    prefs.edit().putString("lookWake", sig).putLong("lookWakeAt", System.currentTimeMillis()).apply()
  }
  /** The person went back to their agent: no more looks, and the service stops waking this phone for them. */
  fun stop() { Store.app.getSystemService(AlarmManager::class.java).cancel(alarm()); Jobs.cancelAlarms(); val token = Link.token
    if (Store.ownAccount != null && token != null && prefs.getString("lookWake", "")!!.isNotEmpty()) Brain.scope.launch(Dispatchers.IO) { runCatching { OwnMind.service.wake(token, emptyList()) } }
    prefs.edit().remove("lookWake").remove("lookWakeAt").apply() }
  /** Forget everything: the schedule goes with the account on the service; here the alarm and all look state go. */
  fun forget() { Store.app.getSystemService(AlarmManager::class.java).cancel(alarm()); Store.app.getSystemService(JobScheduler::class.java).cancel(JOB)
    prefs.edit().remove("lookWake").remove("lookWakeAt").remove("lookDone").remove("lookSaid").remove("lookLast").commit() }
  /** Something says a look may be due: do it in an expedited job, which Android lets reach the internet even in Doze. */
  fun woken(why: String) { if (!on) return; last = "woken $why"
    val js = Store.app.getSystemService(JobScheduler::class.java); val c = ComponentName(Store.app, Check::class.java)
    val ok = runCatching { js.schedule(JobInfo.Builder(JOB, c).setExpedited(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
    // out of expedited quota: an ordinary job, which waits for Android's next window
    if (!ok) runCatching { js.schedule(JobInfo.Builder(JOB, c).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(30 * 60_000L).build()) } }

  // ---- one look
  private fun inCall() = Store.app.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
  /** Did they say anything after the last thing Pip wrote first? */
  private fun answered(): Boolean { val i = Brain.log.indexOfLast { it.id.startsWith("look-") }; return i < 0 || Brain.log.drop(i + 1).any { it.mine } }
  /** One look, if one is due. Every failure is silent: no internet, allowance used up, service down. Never twice for one time. */
  suspend fun due(why: String) {
    if (!on || !lock.tryLock()) return
    try { OwnMind.alone { look(why) } ?: run { last = "busy chatting" } } finally { lock.unlock(); withContext(Dispatchers.Main) { plan() } }
  }
  private suspend fun look(why: String) {
    val now = Instant.now(); val t = now.toEpochMilli(); val said = said(); val started = p; val account = Store.ownAccount
    val s = withContext(Dispatchers.Main) { LookRules.Situation(Minds.isOwn, Brain.front, inCall(), prefs.getLong("seenAt", 0), prefs.getLong("lookLast", 0), said, answered(), Bells.all.any { it.at in t..t + 18 * 3_600_000L }) }
    val chatAtStart = withContext(Dispatchers.Main) { Brain.log.lastOrNull()?.id }
    val (slot, reason) = rules.gate(started, zone, now, s, done())
    last = reason; android.util.Log.i("PipLooks", "$why: $reason")
    if (slot == null) return
    // taken before anyone thinks: a second wake for this time finds it done, even if this one never finishes
    prefs.edit().putString("lookDone", (done().filter { it > t - 3 * 86_400_000L } + slot.toEpochMilli()).joinToString(" ")).putLong("lookLast", t).commit()
    val lang = Minds.lang ?: Rules.shared.startLanguage()
    val (words, recent) = withContext(Dispatchers.Main) {
      val z = now.atZone(zone); val two = t - 48 * 3_600_000L
      val chat = Brain.log.filter { it.text.isNotBlank() || it.card != null }.takeLast(16).map { LookRules.Line(it.at, it.mine, it.card?.title?.takeIf { _ -> it.text.isBlank() } ?: it.text, it.id.startsWith("look-")) }
      val sad = Brain.log.any { it.mine && it.at > two && Rules.shared.sad(it.text) }
      rules.context(z, lang, Brain.you, p, Minds.notes.map { Minds.care.annotate(it, Minds.meta[it], z, asked = true) }, Bells.all.map { LookRules.Note(it.at, it.text) }, chat, said, s.said.isNotEmpty() && !s.answered, sad) to
        (said.map { it.text } + Brain.log.filter { !it.mine }.takeLast(3).map { it.text })
    }
    val soul = Store.app.assets.open("soul.md").bufferedReader().use { it.readText() }
    val reply = try { OwnMind.service.look(rules.system(soul), words) } catch (e: CancellationException) { throw e } catch (e: Exception) {
      last = "failed " + ((e as? ThinkingService.Failure)?.reason ?: e.javaClass.simpleName); android.util.Log.i("PipLooks", last); return }
    val out = rules.check(reply, lang, words, recent, Brain.you)
    // Recheck at delivery, on the UI thread: opening, switching or changing quiet hours while he thought cancels delivery.
    withContext(Dispatchers.Main) {
      val unchanged = prefs.getLong("seenAt", 0) == s.closedAt && Brain.log.lastOrNull()?.id == chatAtStart
      val deliver = account == Store.ownAccount && rules.mayDeliver(started, p, zone, Instant.now(), Minds.isOwn, Brain.front, inCall(), unchanged)
      last = if (!deliver) "changed meanwhile" else out.why; android.util.Log.i("PipLooks", "$why: $last")
      val text = out.text
      if (deliver && text != null) {
        keepSaid(said + LookRules.Said(t, text, slot.toEpochMilli()))
        OwnMind.wroteFirst(text, now.atZone(zone))
        // what he asked about is never asked about again, here or in the chat
        Minds.notes.filter { Minds.meta[it]?.kind in setOf("plan", "worry", "person", "pet") && Minds.care.mentioned(text, it) }.forEach { Minds.asked(it, true) }
        Brain.wrote(Msg("look-" + slot.toEpochMilli(), false, text, mood = out.mood))
      }
    }
  }
}

/** This phone's own clock for the looks, for phones without push and when a push is lost. */
class LookAlarm : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { Looks.woken("alarm"); Looks.plan() }
}
