package com.arbos.pip

import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * The den's life between visits (DenRoom.kt draws it): what is in the room and where, how the plant is doing, and
 * what Pip changed while the app was closed. Saved on the phone as one line (Store prefs "den"); pure, tested.
 *
 * - The plant grows a little on every day he is visited (never more than once a day), from the reference's size up.
 *   After five days without a visit it droops; on the next visit he waters it straight away and it stands up again.
 *   Nothing is said about it: the plant is his, not a chore.
 * - While the app is closed for half an hour or more, at most once in 20 hours, he changes one thing: brings something
 *   in (Aphrodite's set, DenItems.kt), takes something out, swaps one for another, hangs or takes down the picture,
 *   or moves the furniture (the pot and the shelf change sides; the tower goes with the shelf). One opening in three
 *   of those, at most once a day, you catch him at it: carrying the new thing, he freezes, looks at you, and carries on.
 * - The season's own thing (a little fir, tulips, a sun hat, a pumpkin) stands on the window sill, by the calendar.
 * - Away under ten minutes, everything is where it was left (the tower still down, if it was); longer, he has tidied.
 */
object DenLife {
  /** A loose thing where it was left: its name in the room, where, and its turn. */
  data class Placed(val name: String, val x: Float, val y: Float, val a: Float)
  data class State(
    val growth: Float = .6f, val lastDay: Long = -1, val visits: Int = 0,
    val floor: String? = null, val sill: String? = null, val picture: Boolean = false, val swapped: Boolean = false,
    val seenAt: Long = 0L, val movedAt: Long = 0L, val caughtAt: Long = 0L, val placed: List<Placed> = emptyList())
  enum class Change { NONE, BRING, TAKE, SWAP, HANG, UNHANG, SIDES }
  /** What opening the app finds: the state to keep, the change he made (and the thing it was about, and where), whether
   *  you catch him at it (then the room is shown as it was before it, and he finishes it in front of you), how droopy
   *  the plant is, and whether the room is as it was left. */
  data class Opening(val state: State, val before: State, val change: Change, val item: String?, val slot: String?, val caught: Boolean, val wilt: Float, val asLeft: Boolean)

  const val AWAY_MOVE = 30 * 60_000L; const val AWAY_TIDY = 10 * 60_000L; const val MOVE_GAP = 20 * 3_600_000L
  /** What fits where: the floor slot takes anything up to 22 lights across; the sill, small things up to 20. */
  val FLOOR = listOf("stool", "floor_cushion", "wooden_crate", "teapot", "cup", "little_radio", "ball", "watering_can", "globe")
  val SILL = listOf("teapot", "cup", "little_radio", "ball", "globe")

  /** The season by the calendar month (northern or southern half of the world by the zone): 0 winter .. 3 autumn. */
  fun season(month: Int, south: Boolean = false): Int { val m = if (south) (month + 5) % 12 + 1 else month
    return when (m) { 12, 1, 2 -> 0; 3, 4, 5 -> 1; 6, 7, 8 -> 2; else -> 3 } }

  fun open(s: State, nowMs: Long, zone: ZoneId, seed: Long = nowMs / MOVE_GAP): Opening {
    val day = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toEpochDay()
    if (s.lastDay < 0) { val n = s.copy(lastDay = day, visits = 1, seenAt = nowMs); return Opening(n, n, Change.NONE, null, null, false, 0f, true) }
    val away = nowMs - s.seenAt; val daysAway = day - s.lastDay
    var n = s.copy(seenAt = nowMs)
    if (daysAway >= 1) n = n.copy(lastDay = day, visits = s.visits + 1, growth = (s.growth + .02f).coerceAtMost(1f))
    val wilt = if (daysAway >= 5) ((daysAway - 4) * .25f).coerceAtMost(1f) else 0f
    val asLeft = away < AWAY_TIDY
    if (!asLeft) n = n.copy(placed = emptyList())
    if (away < AWAY_MOVE || nowMs - s.movedAt < MOVE_GAP) return Opening(n, n, Change.NONE, null, null, false, wilt, asLeft)
    val r = Random(seed)
    val before = n
    val opts = ArrayList<Change>()
    if (n.floor == null || n.sill == null) { opts += Change.BRING; opts += Change.BRING }
    if (n.floor != null || n.sill != null) { opts += Change.TAKE; opts += Change.SWAP; opts += Change.SWAP }
    opts += if (n.picture) Change.UNHANG else Change.HANG
    opts += Change.SIDES
    val ch = opts[r.nextInt(opts.size)]
    val present = setOfNotNull(n.floor, n.sill)
    fun pick(from: List<String>) = from.filter { it !in present }.let { if (it.isEmpty()) null else it[r.nextInt(it.size)] }
    var item: String? = null; var slot: String? = null
    when (ch) {
      Change.BRING -> { slot = if (n.floor == null && (n.sill != null || r.nextBoolean())) "floor" else "sill"; item = pick(if (slot == "floor") FLOOR else SILL)
        n = if (slot == "floor") n.copy(floor = item) else n.copy(sill = item) }
      Change.TAKE -> { slot = if (n.floor != null && (n.sill == null || r.nextBoolean())) "floor" else "sill"; item = if (slot == "floor") n.floor else n.sill
        n = if (slot == "floor") n.copy(floor = null) else n.copy(sill = null) }
      Change.SWAP -> { slot = if (n.floor != null && (n.sill == null || r.nextBoolean())) "floor" else "sill"; item = pick(if (slot == "floor") FLOOR else SILL)
        n = if (slot == "floor") n.copy(floor = item) else n.copy(sill = item) }
      Change.HANG -> { n = n.copy(picture = true); item = "framed_picture"; slot = "wall" }
      Change.UNHANG -> { n = n.copy(picture = false); item = "framed_picture"; slot = "wall" }
      Change.SIDES -> n = n.copy(swapped = !n.swapped)
      Change.NONE -> {}
    }
    // caught: only while carrying something in (a thing to put down), one in three, at most once in 20 hours
    val canCatch = (ch == Change.BRING || ch == Change.SWAP) && item != null && nowMs - s.caughtAt >= MOVE_GAP
    val caught = canCatch && r.nextInt(3) == 0
    n = n.copy(movedAt = nowMs, caughtAt = if (caught) nowMs else n.caughtAt, placed = emptyList())
    return Opening(n, before.copy(placed = emptyList()), ch, item, slot, caught, wilt, false)
  }

  /** The state as one line: fields by name, the placed things after a bar. */
  fun write(s: State): String = listOf("g=${s.growth}", "d=${s.lastDay}", "v=${s.visits}", "f=${s.floor ?: ""}", "s=${s.sill ?: ""}", "p=${if (s.picture) 1 else 0}",
    "w=${if (s.swapped) 1 else 0}", "seen=${s.seenAt}", "moved=${s.movedAt}", "caught=${s.caughtAt}").joinToString(";") +
    "|" + s.placed.joinToString(";") { "${it.name},${it.x},${it.y},${it.a}" }
  fun read(t: String?): State { if (t.isNullOrBlank()) return State()
    return runCatching {
      val (head, tail) = t.split("|", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
      val m = head.split(";").mapNotNull { f -> f.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
      val placed = tail.split(";").filter { it.isNotBlank() }.mapNotNull { p -> p.split(",").takeIf { it.size == 4 }?.let { Placed(it[0], it[1].toFloat(), it[2].toFloat(), it[3].toFloat()) } }
      State(m["g"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: .6f, m["d"]?.toLongOrNull() ?: -1, m["v"]?.toIntOrNull() ?: 0,
        m["f"]?.takeIf { it.isNotEmpty() && it in FLOOR }, m["s"]?.takeIf { it.isNotEmpty() && it in SILL }, m["p"] == "1", m["w"] == "1",
        m["seen"]?.toLongOrNull() ?: 0L, m["moved"]?.toLongOrNull() ?: 0L, m["caught"]?.toLongOrNull() ?: 0L,
        placed.filter { it.x.isFinite() && it.y.isFinite() && it.a.isFinite() })
    }.getOrDefault(State()) }
}
