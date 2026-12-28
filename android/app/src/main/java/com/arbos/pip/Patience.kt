package com.arbos.pip

/**
 * When someone has finished talking. The phone's recognizer calls every breath an ending, so Pip decides himself: a pause to
 * think is not the end. After a moment of quiet his lights start going out, one by one; any word lights them all again.
 */
object Patience {
  const val LIGHTS = 6
  /** Quiet this long shows the lights; they are all out, and it is sent, after [wait]. */
  const val SHOW = 1300L; private const val DONE = 3200L; private const val MIDWAY = 5200L
  /** Nothing said at all: give up after this long. */
  const val EMPTY = 9000L
  private val OPEN = setOf("and", "but", "or", "so", "because", "if", "that", "the", "a", "an", "to", "of", "with", "my", "for", "is", "was", "um", "uh", "like", "then", "when", "which", "maybe",
    "a", "ale", "alebo", "že", "lebo", "keď", "ak", "tak", "aby", "s", "so", "v", "na", "do", "pre", "je", "bol", "bola", "ehm", "akože", "potom", "možno")
  /** Longer when the last word leaves the sentence hanging. */
  fun wait(words: String): Long { val t = words.trim(); return if (t.endsWith(",") || t.lowercase().trimEnd('.', '…').substringAfterLast(' ') in OPEN) MIDWAY else DONE }
  /** How many lights still burn after [quiet] ms without a word; null while there is nothing to show yet. Zero means send. */
  fun lights(quiet: Long, words: String): Int? { if (words.isBlank() || quiet < SHOW) return null; val end = wait(words)
    return if (quiet >= end) 0 else 1 + ((end - quiet) * LIGHTS - 1).floorDiv(end - SHOW).toInt().coerceIn(0, LIGHTS - 1) }
}
