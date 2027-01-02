package com.arbos.pip

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ComponentName
import android.graphics.*
import androidx.compose.ui.graphics.toArgb
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.widget.*
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Using other apps the way a person would: read what is on the screen, tap, type, scroll, go back.
 * The hard limits live here, not only in the agent's instructions: never in Pip itself, settings, permission pages, installers or the
 * system's own surfaces, never on the lock screen, never into a password field, and never a button that pays, sends, posts, deletes
 * or agrees to something without a fresh held yes from the person. The service that connects this is left out of a Google Play build.
 */
object Screen {
  val supported = BuildConfig.SCREEN
  var svc: AccessibilityService? = null; private set
  val on get() = svc != null
  val component get() = ComponentName(Store.app.packageName, "com.arbos.pip.Fingers")
  /** Switched on in Settings, even before Android has connected it. */
  fun enabled() = supported && (Settings.Secure.getString(Store.app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').any { ComponentName.unflattenFromString(it) == component }
  fun attach(s: AccessibilityService) { svc = s; if (Hands.need == Need.SCREEN) Hands.need = null }
  fun detach(s: AccessibilityService) { if (svc === s) { sign(false); svc = null } }
  /** The app in front, when he can see it. */
  fun front(): String? = runCatching { svc?.rootInActiveWindow?.packageName?.toString() }.getOrNull()

  private val NEVER = setOf("com.android.settings", "com.google.android.settings", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
    "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.systemui", "com.android.vending.billing")
  /** Why this app is out of bounds, or null. */
  private fun never(pkg: CharSequence?): String? { val p = pkg?.toString() ?: return "I can't tell which app this is, so I keep my hands off."
    return when { p == Store.app.packageName -> "That's me. I don't press my own buttons; those are theirs."
      p in NEVER || p.contains("permissioncontroller") || p.contains("packageinstaller") -> "That's a settings, permission or install page. Those are theirs to touch, never mine."; else -> null } }
  private fun locked() = Store.app.getSystemService(KeyguardManager::class.java).isKeyguardLocked
  /** Buttons that pay, buy, send, post, delete, subscribe, install or agree, in a few languages. */
  val RISKY = Regex("\\b(pay|payment|buy|purchase|order|place order|checkout|check out|subscribe|subscription|upgrade|donate|transfer|send|post|publish|tweet|reply all|submit|delete|remove|erase|uninstall|install|accept|agree|confirm|sign up|" +
    "betal|køb|bestil|send|slet|fjern|accepter|acceptér|godkend|bekræft|abonner|installer|kaufen|bezahlen|bestellen|senden|löschen|akzeptieren|bestätigen|zustimmen|abonnieren|installieren|payer|acheter|commander|envoyer|supprimer|accepter|confirmer|" +
    "zaplatiť|platiť|kúpiť|objednať|odoslať|poslať|zverejniť|uverejniť|publikovať|zdieľať|vymazať|zmazať|odstrániť|odinštalovať|inštalovať|nainštalovať|súhlasím|súhlasiť|prijať|potvrdiť|predplatiť|odoberať|previesť|" +
    "pagar|comprar|encomendar|enviar|publicar|eliminar|apagar|excluir|aceitar|aceptar|confirmar|instalar|subscrever|suscribirse|share)\\b", RegexOption.IGNORE_CASE)

  private class El(val ref: String, val node: AccessibilityNodeInfo, val kind: String, val label: String, val value: String)
  private var els = mapOf<String, El>(); private var readOf = ""

  suspend fun act(o: JSONObject): Did { if (!supported) return Did(false, "This version of Pip can't use the screen: the Google Play version leaves it out.", data("unsupported" to true))
    if (svc == null) { Hands.ask(Need.SCREEN); return Did(false, "Using apps is switched off. I've asked them on the phone to switch it on under Accessibility; try again once they say it's on.", data("needs" to "screen")) }
    if (locked()) return Did(false, "The phone is locked. I never look at or touch the lock screen.", data("locked" to true))
    Hands.touched()
    return when (o.optString("do").ifEmpty { "read" }) { "read" -> read(); "tap" -> tap(o); "type" -> type(o); "scroll" -> scroll(o)
      "back" -> global(AccessibilityService.GLOBAL_ACTION_BACK, "Went back."); "home" -> global(AccessibilityService.GLOBAL_ACTION_HOME, "Went to the home screen."); else -> Did(false, "screen takes read, tap, type, scroll, back or home.") } }

  // ---- looking
  /** The window in front. Android sometimes has none for a moment while things change. */
  private suspend fun root(): AccessibilityNodeInfo? { repeat(12) { withContext(Dispatchers.IO) { svc?.rootInActiveWindow?.takeIf { it.packageName != null } }?.let { return it }; delay(150) }; return null }
  /** Android sometimes brings the switch back after Pip was stopped, but without the screen. Then only switching it off and on helps. */
  private fun blind(): Did { val none = runCatching { svc?.windows.isNullOrEmpty() }.getOrDefault(true)
    if (!none) return Did(false, "I can't see the screen just now, so I didn't touch anything. Try again in a moment.")
    Hands.ask(Need.SCREEN); return Did(false, "Android has given me the switch but not the screen; that happens after Pip was stopped. Ask them to switch me off and on again under Accessibility (I've put the button on the phone), then try again.", data("needs" to "screen", "blind" to true)) }
  private suspend fun read(): Did { val root = root() ?: return blind()
    val pkg = root.packageName?.toString().orEmpty(); val out = mutableListOf<El>(); withContext(Dispatchers.IO) { walk(root, out, false) }; els = out.associateBy { it.ref }; readOf = pkg
    val head = "${Acts.label(pkg)} is on the screen" + (if (never(pkg) != null) " (I may look here, but I never touch this one)" else "") + ". ${out.size} things, top to bottom:"
    return Did(true, head + "\n" + out.joinToString("\n") { line(it) }, data("app" to pkg, "count" to out.size)) }
  private fun line(e: El) = "${e.ref} ${e.kind}" + (if (e.label.isNotEmpty()) " \"${e.label}\"" else "") + (if (e.value.isNotEmpty()) " = \"${e.value}\"" else "") +
    listOfNotNull(if (e.node.isCheckable) (if (e.node.isChecked) "on" else "off") else null, if (e.node.isSelected) "selected" else null, if (!e.node.isEnabled) "greyed out" else null).joinToString("") { ", $it" }
  private fun clean(s: CharSequence?) = s?.toString()?.replace(Regex("\\s+"), " ")?.trim()?.take(90).orEmpty()
  /** Everything a person could see or use, with a short ref. A button's own words are part of it, not separate lines. */
  private fun walk(n: AccessibilityNodeInfo, out: MutableList<El>, inside: Boolean) { if (out.size >= 150 || !n.isVisibleToUser) return
    val acts = n.isClickable || n.isLongClickable || n.isEditable || n.isCheckable || n.isScrollable; var took = inside
    val own = if (n.isPassword) "" else clean(n.text).ifEmpty { clean(n.contentDescription) }
    if (acts || !inside && own.isNotEmpty()) {
      val kind = when { n.isPassword -> "password field (hidden; I never read or fill these)"; n.isEditable -> "field"; n.isCheckable -> if (n.className?.contains("Switch") == true) "switch" else "checkbox"
        n.isScrollable -> "list"; n.isClickable || n.isLongClickable -> "button"; else -> "text" }
      val hint = clean(n.hintText); val label = when { n.isPassword -> hint; n.isEditable -> hint.ifEmpty { clean(n.contentDescription) }; n.isClickable && own.isEmpty() -> inner(n).take(90); else -> own }
      val value = if (n.isEditable && !n.isPassword) clean(n.text).takeIf { it != hint }.orEmpty() else ""
      out += El("e${out.size + 1}", n, kind, label, value); if (n.isClickable && !n.isEditable && !n.isScrollable) took = true }
    for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, out, took) } }
  private fun inner(n: AccessibilityNodeInfo): String { val b = StringBuilder(); fun go(x: AccessibilityNodeInfo, d: Int) { if (b.length > 90 || d > 6 || !x.isVisibleToUser || x.isPassword) return
    clean(x.text).ifEmpty { clean(x.contentDescription) }.takeIf { it.isNotEmpty() }?.let { if (b.isNotEmpty()) b.append(" · "); b.append(it) }; for (i in 0 until x.childCount) x.getChild(i)?.let { go(it, d + 1) } }
    for (i in 0 until n.childCount) n.getChild(i)?.let { go(it, 0) }; return b.toString() }

  // ---- touching, within the limits
  private fun stale() = Did(false, "That isn't on the screen any more, or the screen changed since you read it. Read again.", data("stale" to true))
  private fun refuse(why: String, k: String) = Did(false, why, data("refused" to k))
  /** The element meant by a ref from the last read, still there. */
  private suspend fun find(target: String): El? { val t = target.trim(); val now = root()?.packageName?.toString(); if (now != readOf) return null
    val e = els[t.lowercase()] ?: els.values.firstOrNull { it.label.equals(t, true) } ?: return null; return e.takeIf { withContext(Dispatchers.IO) { it.node.refresh() && it.node.isVisibleToUser } } }
  private suspend fun here(): Did? { val r = root() ?: return blind(); return never(r.packageName)?.let { refuse(it, "place") } }
  private fun pressable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? { var x: AccessibilityNodeInfo? = n; var d = 0; while (x != null && d < 8) { if (x.isClickable) return x; x = x.parent; d++ }; return null }
  private fun risky(words: String) = RISKY.containsMatchIn(words)

  private suspend fun tap(o: JSONObject): Did { here()?.let { return it }; val e = find(o.optString("target")) ?: return stale(); never(e.node.packageName)?.let { return refuse(it, "place") }
    val p = withContext(Dispatchers.IO) { pressable(e.node) } ?: e.node; val words = withContext(Dispatchers.IO) { listOf(e.label, inner(p), clean(p.contentDescription), clean(p.text)).filter { it.isNotEmpty() }.distinct().joinToString(" ") }
    // a button without a name could be anything, a Send arrow too
    if (words.isBlank() && !Hands.allowed("unnamed button", o.optString("approval")))
      return Did(false, "That button has no name, so I can't tell what it does and didn't press it. Find another way, or ask them with a pip_card that has a hold action and says \"unnamed button\" and what you think it does; then tap again with approval set to that card's title.", data("refused" to "needs_approval", "button" to ""))
    if (risky(words) && !Hands.allowed(words, o.optString("approval")))
      return Did(false, "\"${e.label.ifEmpty { words }.take(60)}\" looks like it pays, buys, sends, posts, deletes or agrees to something, so I didn't press it. First ask them with a pip_card that has a hold action and names this button; once they have held it, tap again with approval set to that card's title.", data("refused" to "needs_approval", "button" to e.label))
    val ok = withContext(Dispatchers.IO) { p.performAction(AccessibilityNodeInfo.ACTION_CLICK) } || touch(p)
    if (!ok) return Did(false, "I tried to tap \"${e.label}\", but the app didn't take it.")
    delay(900); val after = read(); return Did(true, "Tapped \"${e.label.ifEmpty { e.ref }}\".\n" + after.text, after.data) }

  private suspend fun type(o: JSONObject): Did { here()?.let { return it }; val text = o.optString("text"); val t = o.optString("target")
    val e = if (t.isNotEmpty()) find(t) ?: return stale() else null; val n = e?.node ?: root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return Did(false, "Say which field, with a ref from read.")
    never(n.packageName)?.let { return refuse(it, "place") }
    if (n.isPassword) return refuse("That's a password field. I never type into those; they can fill it in themselves.", "password")
    if (!n.isEditable) return Did(false, "\"${e?.label ?: "That"}\" isn't a text field.")
    // a card number or a long code is theirs to type
    val digits = text.filter { it.isDigit() }; if (digits.length in 13..19 && text.all { it.isDigit() || it == ' ' || it == '-' }) return refuse("That looks like a card number. I never type those; they can.", "secret")
    n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })) return Did(false, "The field didn't take the text.")
    var said = "Typed \"${text.take(80)}\"" + (e?.label?.takeIf { it.isNotEmpty() }?.let { " into \"$it\"" } ?: "") + "."
    if (o.optBoolean("enter")) { val search = Regex("search|søg|such|find|url|address|adresse|query|go to", RegexOption.IGNORE_CASE).containsMatchIn(listOfNotNull(n.viewIdResourceName, clean(n.hintText), e?.label).joinToString(" "))
      // in a message field enter sends, so it needs the same yes as a Send button
      if (!search && !Hands.allowed("send " + (e?.label ?: ""), o.optString("approval"))) said += " I didn't press enter: here it may send. Ask with a held card that names sending first."
      else if (n.performAction(AccessibilityAction.ACTION_IME_ENTER.id)) said += " Pressed enter." else said += " Enter didn't work here." }
    delay(800); val after = read(); return Did(true, said + "\n" + after.text, after.data) }

  private suspend fun scroll(o: JSONObject): Did { here()?.let { return it }; val d = o.optString("direction").ifEmpty { "down" }; val t = o.optString("target")
    val n = (if (t.isNotEmpty()) find(t)?.node else null) ?: root()?.let { withContext(Dispatchers.IO) { biggest(it) } }
    val act = when (d) { "up" -> AccessibilityAction.ACTION_SCROLL_UP; "left" -> AccessibilityAction.ACTION_SCROLL_LEFT; "right" -> AccessibilityAction.ACTION_SCROLL_RIGHT; else -> AccessibilityAction.ACTION_SCROLL_DOWN }
    val ok = n != null && (n.performAction(act.id) || n.performAction(if (d == "up" || d == "left") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) || swipe(d)
    if (!ok) return Did(false, "Nothing here scrolls that way.")
    delay(700); val after = read(); return Did(true, "Scrolled $d.\n" + after.text, after.data) }
  private fun biggest(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? { root ?: return null; var best: AccessibilityNodeInfo? = null; var area = 0; val r = Rect()
    fun go(n: AccessibilityNodeInfo, d: Int) { if (d > 30 || !n.isVisibleToUser) return; if (n.isScrollable) { n.getBoundsInScreen(r); val a = r.width() * r.height(); if (a > area) { area = a; best = n } }; for (i in 0 until n.childCount) n.getChild(i)?.let { go(it, d + 1) } }
    go(root, 0); return best }
  private suspend fun global(a: Int, said: String): Did { if (svc?.performGlobalAction(a) != true) return Did(false, "That didn't work."); delay(800); val after = read(); return Did(true, said + "\n" + after.text, after.data) }

  // ---- a finger, when an app ignores the plain way
  private suspend fun gesture(path: Path, ms: Long): Boolean { val s = svc ?: return false; val shown = signView != null; sign(false)
    val ok = suspendCancellableCoroutine { k -> val sent = s.dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(), object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(g: GestureDescription?) { if (k.isActive) k.resume(true) }; override fun onCancelled(g: GestureDescription?) { if (k.isActive) k.resume(false) } }, null); if (!sent && k.isActive) k.resume(false) }
    if (shown) sign(true); return ok }
  private suspend fun touch(n: AccessibilityNodeInfo): Boolean { val r = Rect(); n.getBoundsInScreen(r); if (r.isEmpty) return false; return gesture(Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }, 60) }
  private suspend fun swipe(d: String): Boolean { val m = Store.app.resources.displayMetrics; val w = m.widthPixels.toFloat(); val h = m.heightPixels.toFloat()
    val (a, b) = when (d) { "up" -> PointF(w / 2, h * .3f) to PointF(w / 2, h * .7f); "left" -> PointF(w * .2f, h / 2) to PointF(w * .8f, h / 2); "right" -> PointF(w * .8f, h / 2) to PointF(w * .2f, h / 2); else -> PointF(w / 2, h * .7f) to PointF(w / 2, h * .3f) }
    return gesture(Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y) }, 320) }

  // ---- the sign that he is at work, with Stop
  private var signView: View? = null; private var hide: Job? = null
  /** The sign shows over other apps only; in Pip itself it would cover his own buttons. */
  fun touched() { hide?.cancel(); if (Brain.front) { sign(false); return }; sign(true); hide = Brain.scope.launch { delay(30_000); sign(false) } }
  fun recolour() { if (signView != null) { sign(false); sign(true) } }
  fun sign(show: Boolean) { val s = svc ?: return; val wm = s.getSystemService(WindowManager::class.java)
    if (!show) { hide?.cancel(); signView?.let { runCatching { wm.removeView(it) } }; signView = null; return }
    if (signView != null) return
    val d = s.resources.displayMetrics.density; val skin = Colours.skin(Colours.Place.SHEET, app = false); val hue = skin.ink.toArgb(); val ink = skin.paper.toArgb(); val font = Typeface.create(s.resources.getFont(R.font.hanken), 700, false)
    val box = LinearLayout(s).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding((16 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
      background = GradientDrawable().apply { setColor(ink); cornerRadius = 12 * d; setStroke((2 * d).toInt(), hue) }
      addView(TextView(s).apply { text = "I'm working here"; setTextColor(hue); textSize = 15f; typeface = font })
      addView(TextView(s).apply { text = "Stop"; setTextColor(ink); textSize = 16f; typeface = font; gravity = Gravity.CENTER; minHeight = (44 * d).toInt(); minWidth = (72 * d).toInt(); contentDescription = "Stop Pip"
        background = GradientDrawable().apply { setColor(hue); cornerRadius = 8 * d }; setOnClickListener { Hands.stop() } }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = (14 * d).toInt() }) }
    val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (96 * d).toInt() }
    if (runCatching { wm.addView(box, lp) }.isSuccess) signView = box }
}