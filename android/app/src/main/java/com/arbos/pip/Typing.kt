package com.arbos.pip

/** Main-thread only. The app already samples its face every frame, including during gaps in input. */
internal object Typing {
  private val edits = EditRhythm()
  val voice = VoiceRhythm()
  fun now() = System.nanoTime() / 1_000_000L
  fun count(n: Int) = edits.count(n, now())
  fun sent() = edits.sent(now())
  fun voiceCancelled() = edits.voiceCancelled(now())
  fun current(now: Long) = edits.current(now)
}

internal enum class Beat { START, FOLLOW, FAST, WAIT, BACK, CLEAR, SEND, LEAVE, CANCEL, HEAR, PAUSE }
internal data class Reaction(val beat: Beat, val age: Long, val side: Float, val gaze: Float = 0f) {
  // Keep the gentler second expression throughout when motion is reduced.
  fun settled(reduced: Boolean) = reduced || age >= 280
  fun glanceBack(reduced: Boolean) = !reduced && age in 140..319
}

/** Only the last length and timing survive between edits. Negative length means focus left. */
internal class EditRhythm {
  private var length = -1
  private var at = 0L
  private var beat: Beat? = null
  private var quick = 0
  private val sides = BooleanArray(Beat.values().size)

  private fun begin(next: Beat, now: Long) {
    if (beat != next || now - at >= 650) sides[next.ordinal] = !sides[next.ordinal]
    beat = next
    at = now
  }

  fun count(n: Int, now: Long) {
    val old = length
    if (old == n) return
    length = n
    val gap = now - at
    quick = if (old > 0 && n > old && gap <= 165 && (beat == Beat.START || beat == Beat.FOLLOW || beat == Beat.FAST)) quick + 1 else 0
    when {
      n < 0 -> if (old > 0) begin(Beat.LEAVE, now) else beat = null
      old < 0 && n == 0 -> beat = null
      n == 0 || old - n >= 5 -> begin(Beat.CLEAR, now)
      n < old -> begin(Beat.BACK, now)
      old <= 0 || gap >= 650 -> begin(Beat.START, now)
      quick >= 2 -> begin(Beat.FAST, now)
      else -> begin(Beat.FOLLOW, now)
    }
  }

  fun sent(now: Long) {
    length = -1 // the ensuing focus loss must not replace the send
    begin(Beat.SEND, now)
  }

  fun voiceCancelled(now: Long) = begin(Beat.CANCEL, now)

  fun current(now: Long): Reaction? {
    val event = beat ?: return null
    val age = now - at
    val side = if (sides[event.ordinal]) 1f else -1f
    // Follow across successive lines, even in a long draft.
    val gaze = if (length > 0) ((length - 1) % 26) * .3f - 3.75f else 0f
    val duration = when (event) {
      Beat.SEND, Beat.LEAVE -> 720
      Beat.CANCEL, Beat.CLEAR -> 880
      else -> 650
    }
    if (age >= duration) return if (length > 0) Reaction(Beat.WAIT, age - duration, side, gaze) else null
    return Reaction(event, age, side, gaze)
  }
}

/** Ignore short gaps between syllables. Keep no samples. */
internal class VoiceRhythm {
  private var lastSound: Long? = null
  private var side = -1f
  fun end() { lastSound = null }
  fun hear(level: Float, now: Long): Reaction {
    val last = lastSound
    if (last == null || level > .09f) {
      if (last == null || now - last >= 360) side = -side
      lastSound = now
      return Reaction(Beat.HEAR, 0, side)
    }
    val gap = now - last
    return if (gap >= 360) Reaction(Beat.PAUSE, gap - 360, side) else Reaction(Beat.HEAR, gap, side)
  }
}
