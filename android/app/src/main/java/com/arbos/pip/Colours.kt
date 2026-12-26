package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** One colour decision for the app, alarms, wallpaper, widgets and kept notices. */
object Colours {
  const val BLACK = 6
  val white = Color(0xFFF2F2F0)
  enum class Place { NORMAL, ASKING, SHEET, QUESTION }
  var follow by mutableStateOf(false); private set
  private var phoneDark by mutableStateOf(false)
  private var started = false
  fun index(chosen: Int, follows: Boolean, night: Boolean) = if (follows && night) BLACK else chosen.coerceIn(0, BLACK)
  val shown get() = index(Brain.hue, follow, phoneDark)
  val choosingDay get() = follow && phoneDark && Brain.hue != BLACK
  fun followPhone(on: Boolean) { follow = on; Store.prefs.edit().putBoolean("followPhone", on).apply(); Widget.refresh() }
  fun start() {
    follow = Store.prefs.getBoolean("followPhone", false)
    fun changed(c: android.content.res.Configuration) { phoneDark = c.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES; Widget.refresh(); Screen.recolour() }
    phoneDark = Store.app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
    if (!started) { started = true; Store.app.registerComponentCallbacks(object : android.content.ComponentCallbacks {
      override fun onConfigurationChanged(c: android.content.res.Configuration) { changed(c) }
      override fun onLowMemory() { }
    }) }
  }
  val black get() = shown == BLACK
  fun skin(place: Place = Place.NORMAL): Skin {
    val colour = Color(Hues[shown].second)
    if (black) return when (place) {
      Place.NORMAL -> Skin(white, K)
      Place.ASKING -> Skin(white, Color(0xFF17171A))
      Place.SHEET -> Skin(white, Color(0xFF19191D))
      Place.QUESTION -> Skin(K, white)
    }
    return if (place == Place.ASKING || place == Place.SHEET) Skin(colour, K) else Skin(K, colour)
  }
  fun ink(asking: Boolean = false) = skin(if (asking) Place.ASKING else Place.NORMAL).ink.toArgb()
  fun ground(asking: Boolean = false) = skin(if (asking) Place.ASKING else Place.NORMAL).paper.toArgb()
  fun pick(i: Int) { Brain.picked = i; Store.prefs.edit().putInt("hue", i).apply(); if (follow && phoneDark && i != BLACK) Brain.feel(Mood.GLAD, 2600, "That colour comes out when your phone is light.") }
}
@Composable fun QuestionPaper(s: Skin, content: @Composable (Skin) -> Unit) {
  val paper = if (Colours.black) Colours.skin(Colours.Place.QUESTION) else s
  Box(Modifier.fillMaxWidth().then(if (Colours.black) Modifier.background(paper.paper, RoundedCornerShape(8.dp)).padding(16.dp) else Modifier)) { content(paper) }
}
/** The seven colours as equal squares: one row when seven fit at a full touch size, else four and three, in the middle. */
@Composable fun ColourPicker(s: Skin) = BoxWithConstraints(Modifier.fillMaxWidth()) { val one = maxWidth >= 48.dp * Hues.size + 4.dp * (Hues.size - 1)
  Column(Modifier.fillMaxWidth().semantics { selectableGroup() }, Arrangement.spacedBy(6.dp)) { (if (one) listOf(Hues.indices.toList()) else listOf((0..3).toList(), (4 until Hues.size).toList())).forEach { r ->
    Row(Modifier.fillMaxWidth(), if (one) Arrangement.SpaceBetween else Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { r.forEach { i -> val (name, value) = Hues[i]; val on = Brain.hue == i
      Box(Modifier.size(if (one) 48.dp else 56.dp).semantics { contentDescription = name; selected = on }.border(if (on) 3.dp else 1.dp, s.ink, RoundedCornerShape(6.dp)).padding(if (on) 6.dp else 4.dp).background(Color(value), RoundedCornerShape(3.dp)).clickable(role = Role.RadioButton) { Colours.pick(i) }) } } } } }
