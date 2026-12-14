package org.phioster.jarvis.tools

/**
 * Aus Zahlen wird ein Satz, den die Stimme gut liest. Keine Tausendertrennzeichen
 * und keine Abkuerzungen -- warum, steht in tts/SpeechText.kt.
 */

private val CODES = mapOf(
    0 to "klar", 1 to "überwiegend klar", 2 to "teils bewölkt", 3 to "bedeckt",
    45 to "neblig", 48 to "neblig",
    51 to "leichter Nieselregen", 53 to "Nieselregen", 55 to "starker Nieselregen",
    56 to "gefrierender Nieselregen", 57 to "gefrierender Nieselregen",
    61 to "leichter Regen", 63 to "Regen", 65 to "starker Regen",
    66 to "gefrierender Regen", 67 to "gefrierender Regen",
    71 to "leichter Schneefall", 73 to "Schneefall", 75 to "starker Schneefall",
    77 to "Schneegriesel",
    80 to "Regenschauer", 81 to "Regenschauer", 82 to "kräftige Regenschauer",
    85 to "Schneeschauer", 86 to "kräftige Schneeschauer",
    95 to "Gewitter", 96 to "Gewitter", 99 to "schweres Gewitter",
)

fun wetterWort(code: Int): String = CODES[code] ?: "wechselhaft"

fun wetterSatz(ort: String, tag: String, w: Wetter, phrasing: Phrasing): String =
    if (tag == "morgen") {
        phrasing.variante(
            listOf(
                "Morgen in $ort ${wetterWort(w.codeMorgen)}, ${w.minMorgen} bis ${w.maxMorgen} Grad.",
                "In $ort wird es morgen ${wetterWort(w.codeMorgen)}, zwischen ${w.minMorgen} und ${w.maxMorgen} Grad.",
                "Für morgen sind in $ort ${w.minMorgen} bis ${w.maxMorgen} Grad gemeldet, ${wetterWort(w.codeMorgen)}.",
            ),
        )
    } else {
        phrasing.variante(
            listOf(
                "In $ort ${w.jetztGrad} Grad, ${wetterWort(w.code)}, heute bis ${w.maxGrad} Grad.",
                "$ort meldet ${w.jetztGrad} Grad und ${wetterWort(w.code)}, Höchstwert ${w.maxGrad} Grad.",
                "Gerade ${w.jetztGrad} Grad in $ort, ${wetterWort(w.code)}. Heute bis ${w.maxGrad} Grad.",
            ),
        )
    }
