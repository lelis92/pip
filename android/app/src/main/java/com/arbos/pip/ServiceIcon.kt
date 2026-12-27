package com.arbos.pip

import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.clearAndSetSemantics

object ServiceIcons {
  fun app(id: String) = when (id) { "gmail" -> "com.google.android.gm"; "gcal" -> "com.google.android.calendar"; else -> null }
  fun glyph(id: String) = if (id == "gcal") Glyphs.CALENDAR else Glyphs.MAIL
  /** A missing, disabled or unreadable app always falls back to our one-colour glyph. */
  fun <T> load(id: String, enabled: (String) -> Boolean, icon: (String) -> T): T? = app(id)?.let { p -> runCatching { if (enabled(p)) icon(p) else null }.getOrNull() }
  fun load(id: String, pm: PackageManager): Drawable? = load(id, { pm.getApplicationInfo(it, 0).enabled }, { pm.getApplicationIcon(it) })
}

/** No bundled logo, tint, badge or pixel filter. Adaptive drawables supply their own launcher mask. */
@Composable fun ServiceIcon(id: String, s: Skin, m: Modifier) {
  val pm = androidx.compose.ui.platform.LocalContext.current.packageManager
  val icon = ServiceIcons.load(id, pm)
  if (icon == null) Glyph(ServiceIcons.glyph(id), s.ink, m)
  else Canvas(m.clearAndSetSemantics { }) {
    drawContext.canvas.nativeCanvas.apply {
      val n = save()
      icon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
      if (icon is AdaptiveIconDrawable) clipPath(icon.iconMask)
      icon.draw(this)
      restoreToCount(n)
    }
  }
}
