package org.phioster.jarvis.session

/**
 * Stellt sicher, dass zu jedem Zeitpunkt hoechstens ein Teil der App das
 * Mikrofon haelt. Seit Android 10 bekommt bei gleichzeitigem Zugriff nur eine
 * App echten Ton, alle anderen bekommen Stille ohne Fehlermeldung. Ein
 * doppelter Zugriff soll deshalb laut scheitern statt still.
 */
class MicArbiter {
    var currentOwner: String? = null
        private set

    @Synchronized
    fun acquire(owner: String) {
        val held = currentOwner
        check(held == null) { "Mikrofon gehoert bereits $held, $owner kann es nicht nehmen" }
        currentOwner = owner
    }

    @Synchronized
    fun release(owner: String) {
        val held = currentOwner
        check(held == owner) { "Mikrofon gehoert $held, nicht $owner" }
        currentOwner = null
    }
}
