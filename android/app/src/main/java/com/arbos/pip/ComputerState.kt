package com.arbos.pip

/** Connection facts, with elapsed time for waiting: changing the clock cannot shorten or stretch a gap. */
class ComputerState {
  enum class Kind { HERE, LOOKING, ASLEEP, OFF, UPDATING, UNREACHABLE }
  var online = false; private set
  var seen = 0L; private set
  var why = ""; private set
  var byeAt = 0L; private set
  private var received = -1L
  private var started = -1L
  private var age = 0L
  fun bye(reason: String, at: Long, elapsed: Long) {
    if (reason !in listOf("sleep", "off", "update", "stop") || at <= 0) return
    why = reason; byeAt = at; received = elapsed
  }
  fun restore(reason: String, at: Long) { why = reason; byeAt = at }
  fun peer(on: Boolean, lastSeen: Long, wall: Long, elapsed: Long) {
    online = on
    if (on) { why = ""; byeAt = 0; received = -1; seen = 0; started = -1; age = 0; return }
    if (started < 0) { started = elapsed; seen = lastSeen.takeIf { it > 0 } ?: wall; age = (wall - seen).coerceAtLeast(0) }
    else if (lastSeen > 0 && lastSeen != seen) { seen = lastSeen; started = elapsed; age = (wall - seen).coerceAtLeast(0) }
  }
  fun age(elapsed: Long) = age + if (started < 0) 0 else (elapsed - started).coerceAtLeast(0)
  fun kind(elapsed: Long): Kind {
    if (online) return Kind.HERE
    val matched = byeAt > 0 && seen > 0 && kotlin.math.abs(byeAt - seen) <= 120_000
    // The local receipt also bounds an update when the two computers' clocks disagree.
    val updatingAge = if (received >= 0) (elapsed - received).coerceAtLeast(0) else age(elapsed)
    if (matched) when (why) {
      "sleep" -> return Kind.ASLEEP
      "off", "stop" -> return Kind.OFF
      "update" -> if (age(elapsed) < 180_000 && updatingAge < 180_000) return Kind.UPDATING
    }
    return if (age(elapsed) < 180_000) Kind.LOOKING else Kind.UNREACHABLE
  }
  fun line(elapsed: Long, host: String) = when (kind(elapsed)) {
    Kind.HERE -> "Here"
    Kind.LOOKING -> "Looking for your computer…"
    Kind.ASLEEP -> "Your computer is asleep"
    Kind.OFF -> "Your computer is off"
    Kind.UPDATING -> "Back in a moment"
    Kind.UNREACHABLE -> "Can't reach ${computerName(host)}"
  }
  fun longGap(elapsed: Long) = seen > 0 && age(elapsed) >= 12 * 3_600_000L
}

fun computerName(name: String): String = name.trim().takeUnless { it.isEmpty() || Regex("^[0-9a-f]{12}(, .*)?$", RegexOption.IGNORE_CASE).matches(it) } ?: "your computer"

object ComputerHelp {
  const val REPAIR = "Pip on my phone can't reach this computer. Please run `uvx --refresh --from git+https://github.com/lelis92/pip-codex pip-codex doctor`, then the same with `repair`, and tell me the cause in one sentence."
  const val PERMANENT = "Please make Pip permanent on this computer: run `uvx --refresh --from git+https://github.com/lelis92/pip-codex pip-codex repair` and tell me in one sentence how it is kept running now."
  const val HERMES = "Pip on my phone can't reach this computer. Please check the Hermes gateway and the pip-companion add-on, keep my existing phone pairing, and tell me the cause in one sentence. Ask me before restarting anything."
  fun tip(keep: String) = when (keep) {
    "cloud" -> "I need your own computer, not Codex Cloud."
    "container" -> "I need a lasting home on your own computer."
    "session" -> "I only stay while Codex keeps me running there."
    else -> ""
  }
}
