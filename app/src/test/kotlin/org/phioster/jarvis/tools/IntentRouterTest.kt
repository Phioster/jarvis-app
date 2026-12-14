package org.phioster.jarvis.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Die Grundregel: im Zweifel NICHT greifen. Ein Fehltreffer kapert eine Frage,
 * die das Modell besser beantwortet haette; ein verpasster Treffer kostet nur
 * die alte Geschwindigkeit. Die Tests hier halten vor allem die Grenzfaelle fest.
 */
class IntentRouterTest {

    private val router = IntentRouter()

    @Test
    fun timer_braucht_wort_und_dauer() {
        assertEquals(
            ToolCall("timer", mapOf("sekunden" to "600")),
            router.route("Timer zehn Minuten"),
        )
        assertNull(router.route("Timer"))
        assertNull(router.route("Stell den Timer ab"))
    }

    @Test
    fun null_sekunden_sind_keine_dauer() {
        // „Timer 0 Minuten" ist keine Bitte, sondern ein Verhoerer. Der Router greift
        // nicht, die Frage geht ans Modell.
        assertNull(router.route("Timer 0 Minuten"))
        assertNull(router.route("Timer 0 Sekunden"))
    }

    @Test
    fun wecker_braucht_eine_uhrzeit() {
        assertEquals(
            ToolCall("wecker", mapOf("stunde" to "7", "minute" to "30")),
            router.route("Wecker auf 7 Uhr 30"),
        )
        assertEquals(
            ToolCall("wecker", mapOf("stunde" to "6", "minute" to "0")),
            router.route("weck mich um 6 Uhr"),
        )
        assertNull(router.route("Wecker aus"))
        // „305" ist keine Minute. Lieber die volle Stunde als stillschweigend 7:30.
        assertEquals(
            ToolCall("wecker", mapOf("stunde" to "7", "minute" to "0")),
            router.route("Wecker auf 7 Uhr 305"),
        )
    }

    @Test
    fun kurse_gibt_es_nicht_mehr() {
        assertNull(router.route("Wie teuer ist ein Bitcoin?"))
        assertNull(router.route("Was kostet ein Brot?"))
    }

    @Test
    fun toleranz_aus_nennmass_und_klasse() {
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "H7")), router.route("25 H7"))
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25,5", "klasse" to "h6")), router.route("25,5 h6"))
        // Der Spracherkenner trennt Buchstabe und Zahl gern.
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "h7")), router.route("25 h 7"))
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "js6")), router.route("Toleranz 25 js6?"))
        assertEquals(
            ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "H7", "teil" to "Bohrung")),
            router.route("Bohrung 25 H7"),
        )
        assertEquals(
            ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "h7", "teil" to "welle")),
            router.route("25 h7 welle"),
        )
        // Mit Nennmass davor ist M8 eine Bohrungsklasse, kein Gewinde.
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "M8")), router.route("25 M8"))
    }

    @Test
    fun getippt_wird_weitergereicht() {
        assertEquals(
            ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "H7", "getippt" to "ja")),
            router.route("25 H7", getippt = true),
        )
    }

    @Test
    fun passung_aus_zwei_klassen() {
        val erwartet = ToolCall("passung", mapOf("nennmass" to "25", "bohrung" to "H7", "welle" to "g6"))
        assertEquals(erwartet, router.route("25 H7 g6"))
        assertEquals(erwartet, router.route("25 H7/g6"))
        assertEquals(erwartet, router.route("Passung 25 H7 g6."))
    }

    @Test
    fun toleranzmitte_aus_mass_und_zwei_abmassen() {
        val erwartet = ToolCall("toleranzmitte", mapOf("nennmass" to "25,4", "abmass_oben" to "-0,02", "abmass_unten" to "-0,05"))
        assertEquals(erwartet, router.route("25,4 -0,02 -0,05"))
        assertEquals(erwartet, router.route("25,4 -0,02/-0,05"))
        assertEquals(erwartet, router.route("Mitte von 25,4 minus 0,02 und minus 0,05?"))
        assertEquals(
            ToolCall("toleranzmitte", mapOf("nennmass" to "30", "abmass_oben" to "+0,021", "abmass_unten" to "0")),
            router.route("Toleranzmitte 30 +0,021 0"),
        )
        // Ganze Zahlen ohne das Wort „Mitte" sind eine Rechnung, kein Zeichnungsmass.
        assertNull(router.route("10 minus 3 minus 2"))
        assertNull(router.route("30 0 0"))
    }

    @Test
    fun gewinde_nur_allein() {
        assertEquals(ToolCall("gewinde", mapOf("bezeichnung" to "M8")), router.route("M8"))
        assertEquals(ToolCall("gewinde", mapOf("bezeichnung" to "M8x1")), router.route("Gewinde m 8 mal 1"))
        assertEquals(ToolCall("gewinde", mapOf("bezeichnung" to "M8x1,25")), router.route("M8×1,25?"))
    }

    @Test
    fun werkstatt_muster_greifen_nur_auf_den_ganzen_satz() {
        listOf(
            "Ich brauche 25 h7 Schrauben und zwei Muttern",
            "Stell den Wecker um 7 Uhr",
            "Was ist 25 mal 7",
            "Kauf 25 kg 7 mal",
            "25",
            "H7",
            "Warum heißt es M8?",
        ).forEach { satz ->
            val call = router.route(satz)
            assertTrue(call == null || call.name !in setOf("iso_toleranz", "passung", "gewinde"), "greift faelschlich: $satz")
        }
    }

    @Test
    fun wetter_mit_ort_und_tag() {
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "heute")),
            router.route("Wie wird das Wetter?"),
        )
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "heute", "ort" to "hamburg")),
            router.route("Wie ist das Wetter in Hamburg?"),
        )
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "morgen")),
            router.route("Wie warm wird es morgen?"),
        )
    }

    @Test
    fun wetterwoerter_greifen_nicht_als_wortanfang() {
        assertNull(router.route("Wie warmherzig bist du eigentlich?"))
        assertNull(router.route("Wie kaltschnäuzig ist das denn?"))
    }

    @Test
    fun der_gruss_ist_kein_tag_und_heute_gewinnt() {
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "heute")),
            router.route("Guten Morgen, wie wird das Wetter heute?"),
        )
    }

    @Test
    fun uebermorgen_geht_ans_modell() {
        // Der Abruf holt zwei Tage. Den dritten koennen wir nicht -- also lieber
        // gar nicht greifen, statt den falschen Tag anzusagen.
        assertNull(router.route("Wie wird das Wetter übermorgen?"))
    }

    @Test
    fun der_ort_schluckt_keine_fuellwoerter() {
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "heute", "ort" to "hamburg")),
            router.route("Wie ist das Wetter in Hamburg gerade?"),
        )
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "morgen", "ort" to "bad honnef")),
            router.route("Wie wird das Wetter morgen in Bad Honnef?"),
        )
        assertEquals(
            ToolCall("wetter", mapOf("tag" to "heute", "ort" to "baden-baden")),
            router.route("Wie ist das Wetter in Baden-Baden?"),
        )
    }

    @Test
    fun alles_andere_geht_ans_modell() {
        assertNull(router.route("Wer hat den zweiten Weltkrieg begonnen?"))
        assertNull(router.route("Erzähl mir einen Witz"))
    }

    @Test
    fun diese_saetze_gehoeren_ans_modell() {
        // Jedes Einzelreview hat geprueft, ob die Muster treffen was sie sollen.
        // Keines hat geprueft, ob sie auch treffen was sie NICHT sollen -- daher
        // diese Tabelle. Sie waechst, wenn ein Fehltreffer auffaellt.
        val ansModell = listOf(
            "Wie warm ist ein Backofen normalerweise?",
            "Wie kalt ist flüssiger Stickstoff?",
            "Erklär mir, wie Temperatur gemessen wird",
            "Was ist eigentlich Wetter?",
            "Wie funktioniert eine Stoppuhr über 10 Sekunden?",
            "Wie wird das Wetter am Montag?",
            "Wie wird das Wetter am Wochenende?",
            "Wie wird das Wetter nächste Woche?",
            "Lösch den Timer für 10 Minuten",
            "Stell den Wecker aus, es ist 7 Uhr",
            "Wie teuer ist ein Bitcoin?",
            "Wer hat den zweiten Weltkrieg begonnen?",
        )
        ansModell.forEach { satz -> assertNull(router.route(satz), "greift faelschlich: $satz") }
    }

    @Test
    fun artikel_sind_keine_orte() {
        assertEquals(ToolCall("wetter", mapOf("tag" to "heute")), router.route("Wie ist das Wetter in der Schweiz?"))
        assertEquals(ToolCall("wetter", mapOf("tag" to "heute")), router.route("Wie warm wird es in den Bergen?"))
    }

    // --- Funde der Abschlussdurchsicht ---

    @Test
    fun zahl_mit_endnull_ist_kein_abmass() {
        listOf("250 minus 0,05", "250 -0,05", "100 -0,5", "100 minus 0,5", "20 +0,1", "1,50 -0,05").forEach {
            assertNull(router.route(it), "greift faelschlich: $it")
            assertNull(router.route(it, getippt = true), "greift faelschlich (getippt): $it")
        }
    }

    @Test
    fun kettenrechnung_ist_keine_toleranzmitte() {
        listOf("100 - 0,5 - 0,25", "10 minus 3,5 minus 2", "25 + 0,1 + 0,2", "25,4 minus 0,02 minus 0,05").forEach {
            assertNull(router.route(it), "greift faelschlich: $it")
        }
        assertEquals("toleranzmitte", router.route("25,4 -0,02 -0,05", getippt = true)?.name)
        assertEquals("toleranzmitte", router.route("Mitte 100 minus 0,5 minus 0,25")?.name)
    }

    @Test
    fun timer_mit_kommazahl_oder_zwei_dauern_geht_ans_modell() {
        assertNull(router.route("Timer 1,5 Stunden"))
        assertNull(router.route("Timer 2.5 Minuten"))
        assertNull(router.route("Timer 1 Stunde 30 Minuten"))
        assertEquals(ToolCall("timer", mapOf("sekunden" to "300")), router.route("Timer 5 Minuten"))
    }

    @Test
    fun wecker_mit_zusatz_geht_ans_modell() {
        listOf(
            "Wecker um 7 Uhr abends",
            "Wecker um viertel vor 7 Uhr",
            "Wecker um halb 8 Uhr",
            "Wecker übermorgen um 7 Uhr",
            "Wecker am Montag um 7 Uhr",
        ).forEach { assertNull(router.route(it), "greift faelschlich: $it") }
        assertEquals(ToolCall("wecker", mapOf("stunde" to "6", "minute" to "30")), router.route("Wecker um 6 Uhr 30"))
    }
}
