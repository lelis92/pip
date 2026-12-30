package com.arbos.pip

/**
 * A number with a tracker's unit, said right: "1 cup", "2 cups", "1 káva", "2 kávy", "5 káv", "1.5 kávy", "81.4 kg".
 * The unit is the person's own word, in English or Slovak, as they gave it (either form). Only words known here are
 * inflected; a symbol (kg, km, %) never changes; any other word is never guessed at and is written "3 × word", which
 * is right whatever its form. No Android here.
 */
object Units {
  /** English: one, many. */
  private val EN = listOf("cup" to "cups", "coffee" to "coffees", "espresso" to "espressos", "tea" to "teas", "glass" to "glasses", "drink" to "drinks", "beer" to "beers",
    "bottle" to "bottles", "can" to "cans", "time" to "times", "step" to "steps", "page" to "pages", "chapter" to "chapters", "book" to "books", "pill" to "pills",
    "tablet" to "tablets", "lap" to "laps", "hour" to "hours", "minute" to "minutes", "mile" to "miles", "kilometre" to "kilometres", "kilometer" to "kilometers",
    "litre" to "litres", "liter" to "liters", "kilo" to "kilos", "gram" to "grams", "pound" to "pounds", "run" to "runs", "walk" to "walks", "swim" to "swims",
    "push-up" to "push-ups", "pushup" to "pushups", "cigarette" to "cigarettes", "serving" to "servings", "portion" to "portions", "piece" to "pieces",
    "session" to "sessions", "day" to "days", "night" to "nights", "word" to "words", "apple" to "apples", "egg" to "eggs")
  /** Slovak: 1, 2 to 4, 5 and more (and 0), and the form after a decimal number (genitive singular). */
  private class Sk(val one: String, val few: String, val many: String, val part: String) { val all get() = setOf(one, few, many, part) }
  private val SK = listOf(Sk("káva", "kávy", "káv", "kávy"), Sk("kávička", "kávičky", "kávičiek", "kávičky"), Sk("šálka", "šálky", "šálok", "šálky"),
    Sk("pohár", "poháre", "pohárov", "pohára"), Sk("pohárik", "poháriky", "pohárikov", "pohárika"), Sk("krok", "kroky", "krokov", "kroku"),
    Sk("minúta", "minúty", "minút", "minúty"), Sk("hodina", "hodiny", "hodín", "hodiny"), Sk("strana", "strany", "strán", "strany"),
    Sk("tableta", "tablety", "tabliet", "tablety"), Sk("pivo", "pivá", "pív", "piva"), Sk("čaj", "čaje", "čajov", "čaju"), Sk("fľaša", "fľaše", "fliaš", "fľaše"),
    Sk("cigareta", "cigarety", "cigariet", "cigarety"), Sk("kolo", "kolá", "kôl", "kola"), Sk("beh", "behy", "behov", "behu"), Sk("kniha", "knihy", "kníh", "knihy"),
    Sk("kus", "kusy", "kusov", "kusa"), Sk("porcia", "porcie", "porcií", "porcie"), Sk("deň", "dni", "dní", "dňa"))
  /** Written the same after any number. */
  private val SAME = setOf("kg", "g", "mg", "mcg", "km", "m", "cm", "mi", "l", "dl", "cl", "ml", "h", "hod", "min", "s", "kcal", "cal", "kj", "%", "lb", "lbs", "oz",
    "°c", "°f", "bpm", "mmol/l", "iu", "x", "×", "krát", "€", "eur", "\$", "usd", "czk")
  private fun whole(v: Double) = v == Math.rint(v) && kotlin.math.abs(v) < 1e15
  /** The number, as the phone writes it everywhere: at most two decimals, no trailing zeros. */
  fun num(v: Double) = (Math.round(v * 100) / 100.0).let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
  /** [v] with [unit], in the unit's own language; just the number when there is no unit. */
  fun amount(v: Double, unit: String?): String { val n = num(v); val u = unit?.trim()?.lowercase()?.ifEmpty { null } ?: return n
    if (u in SAME) return "$n $u"
    EN.firstOrNull { u == it.first || u == it.second }?.let { (one, many) -> return "$n ${if (n == "1") one else many}" }
    SK.firstOrNull { u in it.all }?.let { s -> val r = Math.round(v * 100) / 100.0
      if (!whole(r)) return "$n ${s.part}"
      val k = kotlin.math.abs(r.toLong()); return "$n ${if (k == 1L) s.one else if (k in 2..4) s.few else s.many}" }
    return "$n × $u" }
  /** Two ways of writing one unit: "cup" and "cups", "káva" and "káv", "kg" and "KG". */
  fun same(a: String, b: String): Boolean { val x = a.trim().lowercase(); val y = b.trim().lowercase(); if (x == y) return true
    return EN.any { x in it.toList() && y in it.toList() } || SK.any { x in it.all && y in it.all } }
}
