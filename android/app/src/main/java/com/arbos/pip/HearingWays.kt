package com.arbos.pip

import java.util.Locale

/**
 * Which speech recognizers to try, in order, when nobody is there to listen to a recording (Just Pip reads words only).
 * Some phones refuse a regional English on the device (en-GB, en-CA) while en-US works, so that comes second. The phone's
 * ordinary speech service comes last: it is asked to stay offline, but may use the internet.
 */
data class Ear(val onDevice: Boolean, val lang: String? = null)
object HearingWays {
  fun ways(locale: Locale, onDevice: Boolean, ordinary: Boolean): List<Ear> = buildList {
    if (onDevice) { add(Ear(true)); if (locale.language == "en" && locale.country != "US") add(Ear(true, "en-US")) }
    if (ordinary) add(Ear(false))
  }
}
