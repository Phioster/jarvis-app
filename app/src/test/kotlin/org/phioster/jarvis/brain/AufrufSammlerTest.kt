package org.phioster.jarvis.brain

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.phioster.jarvis.tools.ToolCall
import org.phioster.jarvis.tools.ToolSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AufrufSammlerTest {

    @Test
    fun ohne_aufruf_kommt_nichts() {
        assertNull(AufrufSammler().ersterAufruf())
    }

    @Test
    fun argumente_in_stuecken_werden_zusammengesetzt() {
        val s = AufrufSammler()
        s.name(0, "iso_toleranz")
        s.argumente(0, """{"nennmass":""")
        s.argumente(0, """"25","kla""")
        s.argumente(0, """sse":"H7"}""")
        assertEquals(ToolCall("iso_toleranz", mapOf("nennmass" to "25", "klasse" to "H7")), s.ersterAufruf())
    }

    @Test
    fun fehlender_index_zaehlt_als_null() {
        val s = AufrufSammler()
        s.name(null, "gewinde")
        s.argumente(null, """{"bezeichnung":"M8"}""")
        assertEquals(ToolCall("gewinde", mapOf("bezeichnung" to "M8")), s.ersterAufruf())
    }

    @Test
    fun nur_der_erste_von_zwei_aufrufen_zaehlt() {
        val s = AufrufSammler()
        s.name(1, "wetter")
        s.argumente(1, """{"tag":"heute"}""")
        s.name(0, "timer")
        s.argumente(0, """{"sekunden":300}""")
        assertEquals(ToolCall("timer", mapOf("sekunden" to "300")), s.ersterAufruf())
    }

    @Test
    fun zahlen_und_wahrheitswerte_werden_text_null_faellt_weg() {
        val s = AufrufSammler()
        s.name(0, "x")
        s.argumente(0, """{"a":25,"b":25.5,"c":true,"d":null,"e":"t"}""")
        assertEquals(ToolCall("x", mapOf("a" to "25", "b" to "25.5", "c" to "true", "e" to "t")), s.ersterAufruf())
    }

    @Test
    fun leere_argumente_sind_ein_aufruf_ohne_argumente() {
        val s = AufrufSammler()
        s.name(0, "wetter")
        assertEquals(ToolCall("wetter", emptyMap()), s.ersterAufruf())
    }

    @Test
    fun kaputtes_json_oder_fehlender_name_ist_kein_aufruf() {
        val kaputt = AufrufSammler().apply { name(0, "timer"); argumente(0, """{"sekunden":""") }
        assertNull(kaputt.ersterAufruf())
        val ohneName = AufrufSammler().apply { argumente(0, """{"sekunden":300}""") }
        assertNull(ohneName.ersterAufruf())
        val keinObjekt = AufrufSammler().apply { name(0, "timer"); argumente(0, "[1,2]") }
        assertNull(keinObjekt.ersterAufruf())
    }

    @Test
    fun wiederholter_name_wird_nicht_verdoppelt() {
        val s = AufrufSammler()
        s.name(0, "timer")
        s.name(0, "timer")
        s.argumente(0, """{"sekunden":"60"}""")
        assertEquals("timer", s.ersterAufruf()?.name)
    }

    @Test
    fun werkzeuge_im_openai_format() {
        val spec = ToolSpec("timer", "Stellt einen Timer.", """{"type":"object","properties":{"sekunden":{"type":"integer"}}}""", 1_000L)
        val eins = werkzeugeAlsJson(listOf(spec)).single().jsonObject
        assertEquals("function", eins.getValue("type").jsonPrimitive.content)
        val f = eins.getValue("function").jsonObject
        assertEquals("timer", f.getValue("name").jsonPrimitive.content)
        assertEquals("Stellt einen Timer.", f.getValue("description").jsonPrimitive.content)
        assertEquals("object", f.getValue("parameters").jsonObject.getValue("type").jsonPrimitive.content)
    }

    @Test
    fun unlesbares_schema_wird_ein_leeres_objekt() {
        val spec = ToolSpec("x", "y", "{}", 1_000L)
        val kaputt = ToolSpec("z", "y", "kein json", 1_000L)
        val liste = werkzeugeAlsJson(listOf(spec, kaputt)).jsonArray
        assertEquals("object", liste[1].jsonObject.getValue("function").jsonObject.getValue("parameters").jsonObject.getValue("type").jsonPrimitive.content)
    }

    @Test
    fun erst_zwei_ablehnungen_in_folge_schalten_werkzeuge_ab() {
        val m = WerkzeugMerker()
        assertTrue(m.darf("a"))
        m.abgelehnt("a")
        assertTrue(m.darf("a"))
        m.angenommen("a")
        m.abgelehnt("a")
        assertTrue(m.darf("a"))
        m.abgelehnt("a")
        assertFalse(m.darf("a"))
        assertTrue(m.darf("b"))
    }

    @Test
    fun zwei_aufrufe_ohne_index_nur_der_erste() {
        val s = AufrufSammler()
        s.name(null, "rechnen"); s.argumente(null, """{"ausdruck":"1+1"}""")
        s.name(null, "timer"); s.argumente(null, """{"sekunden":60}""")
        assertEquals(ToolCall("rechnen", mapOf("ausdruck" to "1+1")), s.ersterAufruf())
    }
}
