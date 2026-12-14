package org.phioster.jarvis.werkstatt

import org.junit.Assert.assertEquals
import org.junit.Test

class WerkstattTextTest {

    @Test fun toleranzNenntTeilAbmasseUndGrenzmasse() {
        assertEquals(
            "Bohrung 25 H7: plus 21 und 0 Mikrometer. Kleinstmaß 25,000, Größtmaß 25,021 Millimeter.",
            toleranzSatz(25.0, "H7"),
        )
        assertEquals(
            "Welle 25 g6: minus 7 und minus 20 Mikrometer. Kleinstmaß 24,980, Größtmaß 24,993 Millimeter.",
            toleranzSatz(25.0, "g6"),
        )
        assertEquals(
            "Welle 25,5 h6: 0 und minus 13 Mikrometer. Kleinstmaß 25,487, Größtmaß 25,500 Millimeter.",
            toleranzSatz(25.5, "h6"),
        )
    }

    @Test fun halbeMikrometerBekommenVierStellen() {
        assertEquals(
            "Welle 25 js6: plus 6,5 und minus 6,5 Mikrometer. Kleinstmaß 24,9935, Größtmaß 25,0065 Millimeter.",
            toleranzSatz(25.0, "js6"),
        )
    }

    @Test fun toleranzOhneWerteSagtDasEhrlich() {
        assertEquals("Für 450 Millimeter habe ich bei H7 keine Werte.", toleranzSatz(450.0, "H7"))
        assertEquals("Für 0 Millimeter habe ich bei H7 keine Werte.", toleranzSatz(0.0, "H7"))
        assertEquals("H77 kenne ich nicht.", toleranzSatz(25.0, "H77"))
    }

    @Test fun passungenJeNachArt() {
        assertEquals("25 H7 g6: Spielpassung. Mindestspiel 7, Höchstspiel 41 Mikrometer.", passungSatz(25.0, "H7", "g6"))
        assertEquals("25 H7 p6: Übermaßpassung. Mindestübermaß 1, Höchstübermaß 35 Mikrometer.", passungSatz(25.0, "H7", "p6"))
        assertEquals("25 H7 k6: Übergangspassung. Höchstspiel 19, Höchstübermaß 15 Mikrometer.", passungSatz(25.0, "H7", "k6"))
    }

    @Test fun passungNimmtDieErsteKlasseAlsBohrung() {
        // Gesprochen kommt alles klein oder alles gross an.
        assertEquals(passungSatz(25.0, "H7", "g6"), passungSatz(25.0, "h7", "G6"))
    }

    @Test fun passungOhneWerte() {
        assertEquals("X9 kenne ich nicht.", passungSatz(25.0, "X9", "g6"))
        assertEquals("z9 kenne ich nicht.", passungSatz(25.0, "H7", "z9"))
        assertEquals("Für 450 Millimeter habe ich keine Werte.", passungSatz(450.0, "H7", "g6"))
    }

    @Test fun allgemeintoleranz() {
        assertEquals("120 mittel: plus/minus 0,3 Millimeter.", allgemeinSatz(120.0, "m"))
        assertEquals("120 mittel: plus/minus 0,3 Millimeter.", allgemeinSatz(120.0, "Mittel"))
        assertEquals("2 fein: plus/minus 0,05 Millimeter.", allgemeinSatz(2.0, "f"))
        assertEquals("10 sehr grob: plus/minus 1 Millimeter.", allgemeinSatz(10.0, "sehr grob"))
        assertEquals("Für 3000 Millimeter gibt es in Klasse fein keinen Wert.", allgemeinSatz(3000.0, "fein"))
        assertEquals("Für 0,2 Millimeter gibt es in Klasse mittel keinen Wert.", allgemeinSatz(0.2, "m"))
        assertEquals("Die Klasse x kenne ich nicht. Es gibt fein, mittel, grob und sehr grob.", allgemeinSatz(10.0, "x"))
    }

    @Test fun gewinde() {
        assertEquals("M8: Steigung 1,25 Millimeter. Kernloch 6,8 Millimeter. Flankendurchmesser 7,188 Millimeter.", gewindeSatz("M8"))
        assertEquals("M8 mal 1: Steigung 1 Millimeter. Kernloch 7 Millimeter. Flankendurchmesser 7,35 Millimeter.", gewindeSatz("M8x1"))
        assertEquals(gewindeSatz("M8x1"), gewindeSatz("m 8 × 1"))
        assertEquals(gewindeSatz("M8x1"), gewindeSatz("M8 mal 1"))
        assertEquals(gewindeSatz("M8"), gewindeSatz("M8x1,25"))
        assertEquals("Das Gewinde M99 habe ich nicht.", gewindeSatz("M99"))
        assertEquals("Das Gewinde Trapez 20 habe ich nicht.", gewindeSatz("Trapez 20"))
    }

    @Test fun drehzahlInBeideRichtungen() {
        assertEquals("Bei 120 Meter pro Minute und Durchmesser 40: 955 Umdrehungen pro Minute.", drehzahlSatz(120.0, null, 40.0))
        assertEquals("Bei 955 Umdrehungen pro Minute und Durchmesser 40: 120 Meter pro Minute.", drehzahlSatz(null, 955.0, 40.0))
        assertEquals("Mir fehlt Schnittgeschwindigkeit oder Drehzahl.", drehzahlSatz(null, null, 40.0))
        assertEquals("Der Durchmesser muss größer als null sein.", drehzahlSatz(120.0, null, 0.0))
    }

    @Test fun rauheitInBeideRichtungen() {
        assertEquals("Vorschub 0,1 bei Radius 0,4: Rz 3,1 und Ra 0,78 Mikrometer, theoretisch.", rauheitSatz(0.1, null, 0.4))
        assertEquals("Für Rz 4 bei Radius 0,4: Vorschub 0,113 Millimeter pro Umdrehung.", rauheitSatz(null, 4.0, 0.4))
        assertEquals("Mir fehlt Vorschub oder Rz.", rauheitSatz(null, null, 0.4))
        assertEquals("Der Radius muss größer als null sein.", rauheitSatz(0.1, null, 0.0))
    }

    @Test fun bohrungOderWelle() {
        assertEquals(listOf("H7", "h7"), klassenFuer("h7", null, getippt = false))
        assertEquals(listOf("H7"), klassenFuer("h7", "Bohrung", getippt = false))
        assertEquals(listOf("h7"), klassenFuer("H7", "die Welle", getippt = false))
        assertEquals(listOf("H7"), klassenFuer("h7", "Loch", getippt = true))
        assertEquals(listOf("H7"), klassenFuer("H7", null, getippt = true))
        assertEquals(listOf("h7"), klassenFuer("h7", null, getippt = true))
        assertEquals(listOf("JS7", "js7"), klassenFuer("Js7", null, getippt = false))
        // Nur als Welle vorhanden: dann auch nur die Welle.
        assertEquals(listOf("h4"), klassenFuer("H4", null, getippt = false))
        assertEquals(emptyList<String>(), klassenFuer("zz9", null, getippt = false))
        assertEquals(emptyList<String>(), klassenFuer("H4", null, getippt = true))
    }

    @Test
    fun rauheitOhneSinnWirdEinSatz() {
        assertEquals("Rz muss größer als null sein.", rauheitSatz(null, -3.0, 0.4))
        assertEquals("Der Vorschub muss größer als null sein.", rauheitSatz(-0.1, null, 0.4))
        assertEquals("Die Schnittgeschwindigkeit muss größer als null sein.", drehzahlSatz(-120.0, null, 40.0))
        assertEquals("Die Drehzahl muss größer als null sein.", drehzahlSatz(null, 0.0, 40.0))
    }
}
