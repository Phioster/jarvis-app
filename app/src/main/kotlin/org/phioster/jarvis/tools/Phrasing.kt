package org.phioster.jarvis.tools

import kotlin.random.Random

/**
 * Waehlt eine von mehreren Formulierungen. Der Zufall wird hereingereicht:
 * im Test fest, im Betrieb echt.
 */
class Phrasing(private val zufall: Random = Random.Default) {
    fun variante(varianten: List<String>): String =
        varianten[zufall.nextInt(varianten.size)]
}
