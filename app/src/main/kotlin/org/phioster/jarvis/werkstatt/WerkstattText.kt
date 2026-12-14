package org.phioster.jarvis.werkstatt

import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * Die fertigen Saetze der Werkstatt-Werkzeuge. Sie werden woertlich gesprochen
 * und angezeigt -- das Sprachmodell formuliert keine dieser Zahlen um. Jeder
 * Satz nennt die Eingabe mit, damit man hoert, WAS gerechnet wurde.
 */

private fun kurz(v: Double, stellen: Int): String =
    fmt(v, stellen).let { if (',' in it) it.trimEnd('0').trimEnd(',') else it }

private fun nenn(v: Double) = kurz(v, 4)

/** Abmass in Mikrometern, auf halbe genau (JS-Klassen haben halbe). */
private fun mikro(mm: Double): Double = (mm * 2000).roundToLong() / 2.0
private fun mikroText(um: Double): String = kurz(abs(um), 1)
private fun abmass(um: Double): String = when {
    um == 0.0 -> "0"
    um > 0 -> "plus ${mikroText(um)}"
    else -> "minus ${mikroText(um)}"
}

private fun buchstaben(k: String) = k.takeWhile { it.isLetter() }
private fun ziffern(k: String) = k.dropWhile { it.isLetter() }
private fun alsBohrung(k: String) = buchstaben(k).uppercase() + ziffern(k)
private fun alsWelle(k: String) = buchstaben(k).lowercase() + ziffern(k)
private fun gibtEs(k: String) = k in Iso286Data.classes

/**
 * Welche Klasse ist gemeint? Die Tabelle unterscheidet Bohrung (H7) und Welle
 * (h7) nur ueber Gross-/Kleinschreibung -- gesprochen ist das nicht zu hoeren.
 *
 * - [teil] nennt „Bohrung"/„Loch" oder „Welle"/„Zapfen": das gilt, auch getippt.
 * - sonst [getippt]: die Schreibweise gilt, wie sie dasteht.
 * - sonst beide Formen, soweit es sie gibt, Bohrung zuerst.
 *
 * Leere Liste heisst: diese Klasse gibt es nicht.
 */
fun klassenFuer(klasse: String, teil: String?, getippt: Boolean): List<String> {
    val k = klasse.trim().replace(" ", "")
    if (k.isEmpty() || !k[0].isLetter()) return emptyList()
    val wort = teil?.lowercase().orEmpty()
    val kandidaten = when {
        "bohr" in wort || "loch" in wort -> listOf(alsBohrung(k))
        "well" in wort || "zapf" in wort -> listOf(alsWelle(k))
        getippt -> listOf(k)
        else -> listOf(alsBohrung(k), alsWelle(k))
    }
    return kandidaten.filter(::gibtEs)
}

fun toleranzSatz(nennmass: Double, klasse: String): String {
    if (!gibtEs(klasse)) return "$klasse kenne ich nicht."
    val t = isoTolerance(klasse, nennmass)
        ?: return "Für ${nenn(nennmass)} Millimeter habe ich bei $klasse keine Werte."
    val oben = mikro(t.upper)
    val unten = mikro(t.lower)
    val stellen = if (oben % 1.0 != 0.0 || unten % 1.0 != 0.0) 4 else 3
    val teil = if (partOf(klasse) == Part.BOHRUNG) "Bohrung" else "Welle"
    return "$teil ${nenn(nennmass)} $klasse: ${abmass(oben)} und ${abmass(unten)} Mikrometer. " +
        "Kleinstmaß ${fmt(nennmass + unten / 1000, stellen)}, Größtmaß ${fmt(nennmass + oben / 1000, stellen)} Millimeter."
}

/** Die erste Klasse ist die Bohrung, die zweite die Welle -- gleich, wie sie geschrieben ankommen. */
fun passungSatz(nennmass: Double, bohrung: String, welle: String): String {
    val b = alsBohrung(bohrung.trim())
    val w = alsWelle(welle.trim())
    if (!gibtEs(b)) return "$b kenne ich nicht."
    if (!gibtEs(w)) return "$w kenne ich nicht."
    val f = isoFit(nennmass, b, w) ?: return "Für ${nenn(nennmass)} Millimeter habe ich keine Werte."
    val max = mikro(f.maxClearance)
    val min = mikro(f.minClearance)
    val kopf = "${nenn(nennmass)} $b $w:"
    return when (f.kind) {
        FitKind.SPIEL -> "$kopf Spielpassung. Mindestspiel ${mikroText(min)}, Höchstspiel ${mikroText(max)} Mikrometer."
        FitKind.UEBERMASS -> "$kopf Übermaßpassung. Mindestübermaß ${mikroText(max)}, Höchstübermaß ${mikroText(min)} Mikrometer."
        FitKind.UEBERGANG -> "$kopf Übergangspassung. Höchstspiel ${mikroText(max)}, Höchstübermaß ${mikroText(min)} Mikrometer."
    }
}

private fun allgemeinKlasse(text: String): Klasse? = when (text.trim().lowercase().replace(" ", "")) {
    "f", "fein" -> Klasse.F
    "m", "mittel" -> Klasse.M
    "c", "g", "grob" -> Klasse.C
    "v", "sehrgrob", "sg" -> Klasse.V
    else -> null
}

/** ISO 2768-1, nur Laengenmasse. */
fun allgemeinSatz(nennmass: Double, klasse: String): String {
    val k = allgemeinKlasse(klasse)
        ?: return "Die Klasse ${klasse.trim()} kenne ich nicht. Es gibt fein, mittel, grob und sehr grob."
    val t = linearTolerance(nennmass, k)
        ?: return "Für ${nenn(nennmass)} Millimeter gibt es in Klasse ${k.title} keinen Wert."
    return "${nenn(nennmass)} ${k.title}: plus/minus ${kurz(t, 2)} Millimeter."
}

private val GEWINDE = Regex(
    """^\s*m\s*(\d+(?:[.,]\d+)?)\s*(?:(?:x|×|\*|mal)\s*(\d+(?:[.,]\d+)?))?\s*$""",
    RegexOption.IGNORE_CASE,
)

/** Metrisches ISO-Gewinde: „M8" (Regelgewinde) oder „M8x1" (Feingewinde). */
fun gewindeSatz(bezeichnung: String): String {
    val fehlt = "Das Gewinde ${bezeichnung.trim()} habe ich nicht."
    val m = GEWINDE.matchEntire(bezeichnung) ?: return fehlt
    val d = parseNumber(m.groupValues[1]) ?: return fehlt
    val p = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { parseNumber(it) ?: return fehlt }
    val g = (metricThreads(true) + metricThreads(false))
        .firstOrNull { it.d == d && if (p == null) it.coarse else it.pitch == p }
        ?: return fehlt
    val name = if (g.coarse) "M${nenn(g.d)}" else "M${nenn(g.d)} mal ${nenn(g.pitch)}"
    val d2 = basicThread(g.d, g.pitch).d2
    return "$name: Steigung ${nenn(g.pitch)} Millimeter. Kernloch ${nenn(g.cutDrill)} Millimeter. " +
        "Flankendurchmesser ${kurz(d2, 3)} Millimeter."
}

/** Aus Schnittgeschwindigkeit (m/min) die Drehzahl oder umgekehrt; Durchmesser in mm. */
fun drehzahlSatz(vc: Double?, n: Double?, d: Double): String {
    if (vc == null && n == null) return "Mir fehlt Schnittgeschwindigkeit oder Drehzahl."
    if (!(d > 0)) return "Der Durchmesser muss größer als null sein."
    if (vc != null && !(vc > 0)) return "Die Schnittgeschwindigkeit muss größer als null sein."
    if (vc == null && !(n!! > 0)) return "Die Drehzahl muss größer als null sein."
    return if (vc != null) {
        "Bei ${nenn(vc)} Meter pro Minute und Durchmesser ${nenn(d)}: ${rpm(vc, d).roundToLong()} Umdrehungen pro Minute."
    } else {
        "Bei ${nenn(n!!)} Umdrehungen pro Minute und Durchmesser ${nenn(d)}: ${kurz(cuttingSpeed(n, d), 1)} Meter pro Minute."
    }
}

/** Theoretische Rauheit aus Vorschub (mm/U) und Eckenradius (mm), oder der Vorschub fuer ein Ziel-Rz (µm). */
fun rauheitSatz(vorschub: Double?, rz: Double?, radius: Double): String {
    if (vorschub == null && rz == null) return "Mir fehlt Vorschub oder Rz."
    if (!(radius > 0)) return "Der Radius muss größer als null sein."
    if (vorschub != null && !(vorschub > 0)) return "Der Vorschub muss größer als null sein."
    if (vorschub == null && !(rz!! > 0)) return "Rz muss größer als null sein."
    return if (vorschub != null) {
        "Vorschub ${nenn(vorschub)} bei Radius ${nenn(radius)}: Rz ${kurz(roughnessRz(vorschub, radius), 1)} und " +
            "Ra ${kurz(roughnessRa(vorschub, radius), 2)} Mikrometer, theoretisch."
    } else {
        "Für Rz ${nenn(rz!!)} bei Radius ${nenn(radius)}: Vorschub ${kurz(feedForRz(rz, radius), 3)} Millimeter pro Umdrehung."
    }
}

private fun dezimal(roh: String): java.math.BigDecimal? {
    val t = roh.lowercase().replace("millimeter", "").replace("mm", "")
        .replace("minus", "-").replace("plus", "+").replace('−', '-').replace('–', '-')
        .replace(" ", "").replace(',', '.')
    if (t.isEmpty() || t.count { it == '.' } > 1) return null
    return t.toBigDecimalOrNull()
}

private fun genau(z: java.math.BigDecimal): String =
    if (z.signum() == 0) "0" else z.stripTrailingZeros().toPlainString().replace('.', ',')

private fun abmassGenau(z: java.math.BigDecimal): String = when (z.signum()) {
    0 -> "0"
    1 -> "plus ${genau(z)}"
    else -> "minus ${genau(z.negate())}"
}

/**
 * Mitte einer Toleranz aus Nennmass und zwei Abmassen in Millimetern -- fuer
 * Zeichnungsmasse, deren Abmasse beide im Plus oder beide im Minus liegen.
 * Dezimal genau, nichts wird gerundet. Die Reihenfolge der Abmasse ist egal.
 */
fun mitteSatz(nennmass: String, abmassA: String, abmassB: String): String {
    val n = dezimal(nennmass) ?: return "Das Nennmaß ${nennmass.trim()} verstehe ich nicht."
    val a = dezimal(abmassA) ?: return "Das Abmaß ${abmassA.trim()} verstehe ich nicht."
    val b = dezimal(abmassB) ?: return "Das Abmaß ${abmassB.trim()} verstehe ich nicht."
    if (a.compareTo(b) == 0) return "Beide Abmaße sind gleich, da gibt es keine Mitte."
    val oben = a.max(b)
    val unten = a.min(b)
    val zwei = java.math.BigDecimal(2)
    val mitte = n.add(oben.add(unten).divide(zwei))
    val halb = oben.subtract(unten).divide(zwei)
    return "${genau(n)} ${abmassGenau(oben)} und ${abmassGenau(unten)}: Mitte ${genau(mitte)}, " +
        "plus/minus ${genau(halb)} Millimeter. Kleinstmaß ${genau(n.add(unten))}, Größtmaß ${genau(n.add(oben))}."
}
