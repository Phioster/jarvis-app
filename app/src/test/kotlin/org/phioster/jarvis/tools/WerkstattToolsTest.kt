package org.phioster.jarvis.tools

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.phioster.jarvis.werkstatt.passungSatz
import org.phioster.jarvis.werkstatt.toleranzSatz
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WerkstattToolsTest {
    private val alle = werkstattTools().associateBy { it.spec.name }
    private suspend fun lauf(name: String, vararg args: Pair<String, String>) = alle.getValue(name).run(mapOf(*args)).satz

    @Test
    fun es_gibt_genau_die_acht_werkzeuge() {
        assertEquals(
            setOf("rechnen", "toleranzmitte", "iso_toleranz", "passung", "allgemeintoleranz", "gewinde", "drehzahl", "rauheit"),
            alle.keys,
        )
    }

    @Test
    fun jedes_schema_ist_ein_json_objekt_mit_beschriebenen_feldern() {
        alle.values.forEach { t ->
            val schema = Json.parseToJsonElement(t.spec.schema).jsonObject
            assertEquals("object", schema.getValue("type").jsonPrimitive.content, t.spec.name)
            val felder = schema.getValue("properties").jsonObject
            assertTrue(felder.isNotEmpty(), t.spec.name)
            felder.forEach { (_, f) -> assertTrue(f.jsonObject.getValue("description").jsonPrimitive.content.isNotBlank()) }
            assertTrue(t.spec.beschreibung.length > 20, t.spec.name)
            assertEquals(1_000L, t.spec.fristMs)
        }
    }

    @Test
    fun rechnen_zeigt_die_rechnung_und_spricht_nur_das_ergebnis() = runTest {
        // Am Geraet gehoert (14.12.2026): ein Satz voller Zahlen klingt hoelzern.
        // Gesprochen wird deshalb nur das Ergebnis; die Rechnung steht zum Nachlesen da.
        val antwort = lauf("rechnen", "ausdruck" to "12.5*3.2")
        assertEquals("12,5 mal 3,2 gleich 40.", anzeigeVon(antwort))
        assertEquals("Das ergibt 40.", gesprochenVon(antwort))
        assertEquals("(25,021 minus 25) mal 1000 gleich 21.", anzeigeVon(lauf("rechnen", "ausdruck" to "(25,021 - 25) * 1000")))
        assertEquals("Durch null kann ich nicht teilen.", lauf("rechnen", "ausdruck" to "5/0"))
        assertEquals("Mir fehlt der Ausdruck.", lauf("rechnen"))
    }

    @Test
    fun ohne_trennung_ist_anzeige_gleich_gesprochen() {
        assertEquals("M8: Steigung 1,25.", anzeigeVon("M8: Steigung 1,25."))
        assertEquals("M8: Steigung 1,25.", gesprochenVon("M8: Steigung 1,25."))
        assertEquals("a", anzeigeVon(mitAnzeige("a", "b")))
        assertEquals("b", gesprochenVon(mitAnzeige("a", "b")))
    }

    @Test
    fun toleranz_getippt_nimmt_die_schreibweise() = runTest {
        assertEquals(toleranzSatz(25.0, "H7"), lauf("iso_toleranz", "nennmass" to "25", "klasse" to "H7", "getippt" to "ja"))
        assertEquals(toleranzSatz(25.0, "h7"), lauf("iso_toleranz", "nennmass" to "25", "klasse" to "h7", "getippt" to "ja"))
    }

    @Test
    fun toleranz_gesprochen_ohne_teil_nennt_beide() = runTest {
        assertEquals(
            toleranzSatz(25.0, "H7") + " " + toleranzSatz(25.0, "h7"),
            lauf("iso_toleranz", "nennmass" to "25", "klasse" to "h7"),
        )
    }

    @Test
    fun toleranz_mit_teil_nennt_eines() = runTest {
        assertEquals(toleranzSatz(25.5, "H7"), lauf("iso_toleranz", "nennmass" to "25,5 mm", "klasse" to "h7", "teil" to "Bohrung"))
    }

    @Test
    fun unbrauchbare_argumente_werden_saetze() = runTest {
        assertEquals("Mir fehlt das Nennmaß.", lauf("iso_toleranz", "klasse" to "H7"))
        assertEquals("Mir fehlt die Klasse.", lauf("iso_toleranz", "nennmass" to "25"))
        assertEquals("Das Nennmaß fünfundzwanzig verstehe ich nicht.", lauf("iso_toleranz", "nennmass" to "fünfundzwanzig", "klasse" to "H7"))
        assertEquals("H77 kenne ich nicht.", lauf("iso_toleranz", "nennmass" to "25", "klasse" to "H77"))
        assertEquals("Für 450 Millimeter habe ich bei H7 keine Werte.", lauf("iso_toleranz", "nennmass" to "450", "klasse" to "H7", "teil" to "Bohrung"))
    }

    @Test
    fun passung_allgemein_gewinde() = runTest {
        assertEquals(passungSatz(25.0, "H7", "g6"), lauf("passung", "nennmass" to "25", "bohrung" to "h7", "welle" to "g6"))
        assertEquals("Mir fehlt die Welle.", lauf("passung", "nennmass" to "25", "bohrung" to "H7"))
        assertEquals("120 mittel: plus/minus 0,3 Millimeter.", lauf("allgemeintoleranz", "nennmass" to "120", "klasse" to "mittel"))
        assertTrue(lauf("gewinde", "bezeichnung" to "M8").startsWith("M8: Steigung 1,25"))
    }

    @Test
    fun toleranzmitte() = runTest {
        assertEquals(
            "25,4 minus 0,02 und minus 0,05: Mitte 25,365, plus/minus 0,015 Millimeter. Kleinstmaß 25,35, Größtmaß 25,38.",
            lauf("toleranzmitte", "nennmass" to "25,4", "abmass_oben" to "-0,02", "abmass_unten" to "-0,05"),
        )
        assertEquals("Mir fehlt das untere Abmaß.", lauf("toleranzmitte", "nennmass" to "25,4", "abmass_oben" to "-0,02"))
    }

    @Test
    fun drehzahl_und_rauheit() = runTest {
        assertTrue(lauf("drehzahl", "durchmesser" to "40", "schnittgeschwindigkeit" to "120").endsWith("955 Umdrehungen pro Minute."))
        assertTrue(lauf("drehzahl", "durchmesser" to "40", "drehzahl" to "955").endsWith("120 Meter pro Minute."))
        assertEquals("Mir fehlt Schnittgeschwindigkeit oder Drehzahl.", lauf("drehzahl", "durchmesser" to "40"))
        assertEquals("Mir fehlt der Durchmesser.", lauf("drehzahl", "schnittgeschwindigkeit" to "120"))
        assertTrue(lauf("rauheit", "radius" to "0,4", "vorschub" to "0,1").startsWith("Vorschub 0,1 bei Radius 0,4: Rz 3,1"))
        assertEquals("Mir fehlt der Radius.", lauf("rauheit", "vorschub" to "0,1"))
        assertEquals("Den Radius klein verstehe ich nicht.", lauf("rauheit", "vorschub" to "0,1", "radius" to "klein"))
    }
}
