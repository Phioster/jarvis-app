package org.phioster.jarvis.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MicArbiterTest {

    @Test
    fun einzelner_besitzer_geht_durch() {
        val mic = MicArbiter()
        mic.acquire("stt")
        assertEquals("stt", mic.currentOwner)
        mic.release("stt")
        assertNull(mic.currentOwner)
    }

    @Test
    fun zweiter_besitzer_wird_abgelehnt() {
        val mic = MicArbiter()
        mic.acquire("wake")
        val fehler = assertFailsWith<IllegalStateException> { mic.acquire("stt") }
        assertEquals("Mikrofon gehoert bereits wake, stt kann es nicht nehmen", fehler.message)
    }

    @Test
    fun freigabe_durch_fremden_besitzer_wird_abgelehnt() {
        val mic = MicArbiter()
        mic.acquire("wake")
        assertFailsWith<IllegalStateException> { mic.release("stt") }
    }

    @Test
    fun nach_freigabe_darf_der_naechste_uebernehmen() {
        val mic = MicArbiter()
        mic.acquire("wake")
        mic.release("wake")
        mic.acquire("stt")
        assertEquals("stt", mic.currentOwner)
    }
}
