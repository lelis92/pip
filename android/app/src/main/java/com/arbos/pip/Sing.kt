package com.arbos.pip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.math.*

/** His face is the performer. Picking a style is the only way this scene starts a new song. */
class Sing : Pastime("sing") {
  override val title = "Singing"
  override val status get() = if (Singing.active) "Singing ${Singing.last?.style?.label?.lowercase() ?: ""}" else title
  override val bye = "A little song, just for us"
  override val melt = Melt.SOFT
  override val about get() = if (Singing.active) "Pip singing ${Singing.last?.style?.label}. His mouth follows each note. Use Stop to make him quiet."
    else "Pip is ready to sing. Choose Yodel, Opera, Scat or Lullaby. Each is a short original song in his own robot voice."
  init { line = if (!Brain.sounds) "My sounds are off. I'll wait." else "I've only got little beeps. Let's see how far they go." }
  override fun close() { Singing.stop() }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int {
    val score = Singing.last
    val performing = Singing.active && score != null
    val frame = if (performing) score!!.frame(Singing.seconds) else SingFrame()
    val energy = frame.energy
    val opera = score?.style == SingStyle.OPERA
    val sleepy = score?.style == SingStyle.LULLABY
    // Calm mode keeps a readable, static singing face; no swaying or note-by-note movement.
    val p = if (Brain.calm && performing) Pose(joy = .6f, mw = 2.4f, open = 1.1f, curve = .2f)
    else if (performing) Pose(
      joy = if (sleepy) .6f else .9f,
      hL = if (sleepy) 1.5f else 3.2f - (if (opera) .9f * energy else .3f * energy),
      hR = if (sleepy) 1.5f else 3.2f - (if (opera) .9f * energy else .3f * energy),
      ly = -frame.pitch * .9f,
      mw = if (frame.breath) 1.6f else 2f + (1 - frame.round) * energy * 1.8f,
      open = if (frame.breath) .25f else .25f + energy * (if (opera) 2.6f else 1.7f),
      curve = .18f + (1 - energy) * .8f,
      brow = if (opera) .8f * energy else .15f,
      tilt = if (sleepy) .025f * sin(t * .8f) else .045f * sin(t * 2f),
      y = if (opera) -.35f * energy else -.14f * energy)
    else Pose(joy = .6f, mw = 3.3f, curve = 1.3f)
    face.draw(p, t, out)
    return if (performing && !Brain.calm) 2 else 0
  }

  @Composable override fun Panel(s: Skin) {
    val styles = SingStyle.entries
    Options(styles.map { it.label }, s, { Singing.last?.style == styles[it] },
      names = { "Sing a short original ${styles[it].label.lowercase()}. A different variation each time." }) {
      Singing.start(styles[it])
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
      Btn("Stop", s, Modifier.weight(1f)) { Singing.stop(); line = "All quiet." }
      Btn("Replay", s, Modifier.weight(1f)) { Singing.replay() }
    }
    if (Brain.sounds) BasicText("Tap a style for another little song.", style = s.t(16, 500, lh = 1.3f))
  }
}
