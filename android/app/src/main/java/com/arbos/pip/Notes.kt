package com.arbos.pip

import android.app.*
import android.app.job.*
import android.content.*
import android.graphics.drawable.Icon
import com.google.firebase.*
import com.google.firebase.messaging.*
import kotlinx.coroutines.*

const val CHANNEL = "pip-voice"
class PipApp : Application() {
  override fun onCreate() { super.onCreate(); Store.app = this; val p = Store.prefs
    Brain.calm = p.getBoolean("calm", false); Brain.haptics = p.getBoolean("haptics", true); Brain.sounds = p.getBoolean("sounds", true); Brain.music = p.getBoolean("music", true); Brain.hue = p.getInt("hue", 0); Brain.wake()
    // Android never changes the sound of an existing channel, so a new sound needs a new name. The sound is found by name: its number changes between versions.
    getSystemService(NotificationManager::class.java).run { deleteNotificationChannel("pip"); createNotificationChannel(NotificationChannel("pip-alarm", "Alarms from Pip", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); vibrationPattern = longArrayOf(0, 180, 120, 260, 1900); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        setSound(android.net.Uri.parse("android.resource://$packageName/raw/${resources.getResourceEntryName(R.raw.ring_pip)}"), android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()) })
      createNotificationChannel(NotificationChannel("pip-keep", "Cards kept on the lock screen", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
      createNotificationChannel(NotificationChannel("pip-hands", "While Pip works on your phone", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
      createNotificationChannel(NotificationChannel(CHANNEL, "Messages from Pip", NotificationManager.IMPORTANCE_HIGH).apply {
      setSound(android.net.Uri.parse("android.resource://$packageName/raw/${resources.getResourceEntryName(R.raw.note_pip)}"), android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).build()) }) }
    Bells.plan(); Jobs.load(); Tunes.start()
    if (BuildConfig.FCM_APP.isNotEmpty()) { FirebaseApp.initializeApp(this, FirebaseOptions.Builder().setApplicationId(BuildConfig.FCM_APP).setApiKey(BuildConfig.FCM_KEY).setProjectId(BuildConfig.FCM_PROJECT).setGcmSenderId(BuildConfig.FCM_SENDER).build())
      register() }
    // a safety net if a push is lost, or the phone has no Google services
    getSystemService(JobScheduler::class.java).run { if (getPendingJob(1) == null) schedule(JobInfo.Builder(1, ComponentName(this@PipApp, Check::class.java)).setPeriodic(15 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()) }
    Jobs.plan() }
}
/** Asks Google for this phone's address. It can fail on a fresh or offline phone, so every opening tries again until it works. */
fun register() { if (Link.token == null && BuildConfig.FCM_APP.isNotEmpty()) FirebaseMessaging.getInstance().token.addOnCompleteListener { t -> if (t.isSuccessful) { Link.token = t.result; android.util.Log.i("Pip", "push ready"); Looks.plan() } else android.util.Log.w("Pip", "push not ready", t.exception) } }
/** Two kinds of push arrive here: the agent's room (an id, maybe the words) and Just Pip's service (type wake, no words). */
class Push : FirebaseMessagingService() {
  override fun onNewToken(t: String) { Link.token = t; Brain.scope.launch { Looks.plan() } }
  override fun onMessageReceived(m: RemoteMessage) { if (m.data["type"] == "wake") { android.util.Log.i("Pip", "wake came"); Looks.woken("push"); Jobs.woken("push"); return }
    android.util.Log.i("Pip", "push came"); if (!Brain.front) runBlocking { withTimeoutOrNull(18_000) { Link.visit(m.data["id"], m.data["c"]) } } }
}
class Check : JobService() {
  private var j: Job? = null
  override fun onStartJob(p: JobParameters): Boolean {
    // Just Pip: a look, if one is due. The same for the push's job, the alarm's job and this 15-minute safety net.
    if (p.jobId == Looks.JOB || p.jobId == Jobs.JOB || Minds.isOwn) { if (p.jobId == 1) Update.check(); val why = when (p.jobId) { Looks.JOB -> "wake"; Jobs.JOB -> "alarm"; else -> "check" }
      // watches and the morning note too, on every one of these: whatever is not due does nothing
      j = Brain.scope.launch { if (p.jobId != Jobs.JOB) runCatching { Looks.due(why) }; runCatching { Jobs.due(why) }; jobFinished(p, false) }; return true }
    if (Brain.front) return false; Update.check(); if (Store.device == null) return false; j = Brain.scope.launch { runCatching { Link.visit() }; jobFinished(p, false) }; return true }
  override fun onStopJob(p: JobParameters): Boolean { j?.cancel(); return true }
}

object Notes {
  private val nm get() = Store.app.getSystemService(NotificationManager::class.java)
  private fun act(what: String, m: Msg, value: String, label: String, n: Int, open: Boolean = false) = PendingIntent.getBroadcast(Store.app, m.id.hashCode() * 31 + n, Intent(Store.app, Reply::class.java).setAction(what).putExtra("id", m.id).putExtra("v", value).putExtra("l", label), (if (open) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE) or PendingIntent.FLAG_UPDATE_CURRENT)
  fun show(m: Msg) {
    val c = Store.app; val t = plain(m.text).ifEmpty { if (m.mime?.startsWith("image/") == true) "I made you a picture" else m.name ?: "Something for you" }
    val b = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setColor(Colours.ink()).setAutoCancel(true).setOnlyAlertOnce(true).setWhen(m.at).setShowWhen(true).setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE)
    // what he found and his morning note are his own words: shown whole, as a message, not as a picture card
    val q = m.ask; val k = m.card?.takeUnless { it.spoken }; val bell = CardNotices.due(m)
    if (k != null || q != null) CardNotices.apply(b, m)
    else {
      val pip = Person.Builder().setName("Pip").setIcon(Icon.createWithResource(c, R.mipmap.ic_launcher)).build()
      b.setStyle(Notification.MessagingStyle(Person.Builder().setName("You").build()).addMessage(t.take(900), m.at, pip)).setContentIntent(openApp(c))
    }
    if (bell != null) {
      b.addAction(Notification.Action.Builder(null, "Done", CardNotices.bellAction(m, bell, "done")).build())
      b.addAction(Notification.Action.Builder(null, "10 more minutes", CardNotices.bellAction(m, bell, "later")).build())
    } else if (k?.waits == true && m.done == null) {
      val quick = if (k.layout == "choose") k.items.take(3).map { Act(it.label, "main") } else if (k.layout in listOf("dial", "list")) emptyList() else k.acts.take(3)
      quick.forEachIndexed { i, a ->
        val target = if (a.style == "hold") openApp(c, m.id) else act("card", m, a.style, a.label, 20 + i)
        b.addAction(Notification.Action.Builder(null, if (a.style == "hold") "Open to " + a.label.trim().replaceFirstChar { it.lowercase() } else a.label, target).setAuthenticationRequired(a.style != "no").build())
      }
      if (quick.isEmpty()) b.addAction(Notification.Action.Builder(null, "Open card", openApp(c, m.id)).setAuthenticationRequired(true).build())
    } else if (k != null) b.addAction(Notification.Action.Builder(null, "Got it", act("close", m, "", "", 8)).build())
    else if (q == null) b.addAction(Notification.Action.Builder(null, "Reply", act("reply", m, "", "", 9, true)).addRemoteInput(RemoteInput.Builder("t").setLabel("Reply to Pip").build()).setAllowGeneratedReplies(true).build())
    else if (!q.many) q.options.take(3).forEachIndexed { i, o ->
      val target = if (o.value in Lasting) openApp(c, m.id) else act("answer", m, o.value, o.label, i)
      b.addAction(Notification.Action.Builder(null, o.label, target).setAuthenticationRequired(q.approval && o.value != "deny").build())
    }
    runCatching { nm.notify(m.id.hashCode(), b.build()) }
  }
  fun clear(m: Msg) = nm.cancel(m.id.hashCode()); fun clearAll() = nm.activeNotifications.filter { it.tag == null }.forEach { nm.cancel(it.id) }
  /** After an update Android does not let him open the app by himself, so he says he is back. */
  fun back() { runCatching { nm.notify(972, Notification.Builder(Store.app, CHANNEL).setSmallIcon(R.drawable.ic_note).setColor(Colours.ink()).setAutoCancel(true).setContentTitle("I'm back").setContentText("Version ${BuildConfig.VERSION_NAME}. Tap to see what's new.").setContentIntent(openApp(Store.app)).build()) } }
}
/** Approvals that outlast this one question. They need a held press in the app, never a tap in a notification. */
val Lasting = setOf("always", "session")
class Reply : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { val m = Brain.log.firstOrNull { it.id == i.getStringExtra("id") } ?: return
    if (i.action == "close") Brain.closeCard(m) else if (i.action == "card") Brain.act(m, i.getStringExtra("l")!!, i.getStringExtra("v")!!, null, null) else if (i.action == "answer") Brain.answer(m, i.getStringExtra("v")!!, i.getStringExtra("l")!!) else RemoteInput.getResultsFromIntent(i)?.getCharSequence("t")?.let { Brain.tell(it.toString()) }
    Notes.clear(m); val p = goAsync(); Brain.scope.launch { withTimeoutOrNull(8000) { runCatching { Link.drain() } }; p.finish() } }
}

/** What on this phone keeps his messages from being heard or seen: what it is, what the button says, and where it leads. */
class Snag(val say: String, val fix: String, val go: Intent)
fun snags(c: Context): List<Snag> { val nm = c.getSystemService(NotificationManager::class.java); val pw = c.getSystemService(android.os.PowerManager::class.java); val me = c.packageName; val ch = nm.getNotificationChannel(CHANNEL); val s = android.provider.Settings.EXTRA_APP_PACKAGE
  val mine = Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(s, me).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL)
  return buildList {
    if (!nm.areNotificationsEnabled() || ch?.importance == NotificationManager.IMPORTANCE_NONE) add(Snag("Notifications from me are off.", "Switch them on", Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(s, me)))
    else if (ch != null && (ch.importance < NotificationManager.IMPORTANCE_DEFAULT || ch.sound == null)) add(Snag("My messages are silent.", "Give me my sound back", mine))
    if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL && ch?.canBypassDnd() != true) add(Snag("Do Not Disturb is on. My messages may come without a sound.", "Open Do Not Disturb", Intent("android.settings.ZEN_MODE_SETTINGS")))
    if (!pw.isIgnoringBatteryOptimizations(me)) add(Snag(if (pw.isPowerSaveMode) "Battery saver is on. It can hold my messages back." else "Your phone may put me to sleep. Then I can be late.", "Let me stay awake", Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$me")))) } }