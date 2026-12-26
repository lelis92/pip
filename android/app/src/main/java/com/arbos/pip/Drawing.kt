package com.arbos.pip

/** Routing happens on the phone, never by trusting a model-supplied tier or action. */
object Drawing {
  fun tier(words: String): String = if (Regex("(?iu)\\b(draw\\p{L}*|sketch\\p{L}*|paint\\p{L}*|picture|pixel\\p{L}*|artwork|nakres\\p{L}*|kres\\p{L}*|obráz\\p{L}*)\\b").containsMatchIn(words)) "hard" else "everyday"
  fun encode(rows: List<String>): String {
    require(rows.size == 24 && rows.all { it.length == 24 && it.all { c -> c == '#' || c == '.' } })
    val bytes = ByteArray(72)
    rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#') { val bit = y * 24 + x; bytes[bit / 8] = (bytes[bit / 8].toInt() or (1 shl (7 - bit % 8))).toByte() } } }
    return java.util.Base64.getEncoder().encodeToString(bytes)
  }
}