package org.phioster.jarvis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

/**
 * Ein Theme, nach dem Vorbild von Sanctumd.
 *
 * [accent] ist alles, was man sieht: Text, Symbole, Knoepfe, Marker. Die drei
 * Flaechenstufen tragen die Basisfarbe — diese Toenung ist die Variation
 * zwischen den Presets, nicht eine zweite Tintenfarbe. Zwei Tintenfarben haben
 * sich in Sanctumd nicht bewaehrt: dann widersprechen Knoepfe ihren Beschriftungen.
 *
 * [background] ist zugleich die Tinte AUF dem Akzent (gefuellte Knoepfe), muss
 * also dunkel genug bleiben, um auf einem hellen Akzent lesbar zu sein.
 */
data class Palette(
    val id: String,
    val label: String,
    val accent: Color,
    val background: Color,
    val surface: Color,
    val surfaceHi: Color,
)

val PALETTES: List<Palette> = listOf(
    // Arc-Reactor-Cyan. Der Standard: J.A.R.V.I.S. ist ein HUD, kein Terminal
    // fuer Server — deshalb blau statt gruen, aber dieselbe Bauart.
    Palette("jarvis", "Jarvis", Color(0xFF56CCF2), Color(0xFF0A1017), Color(0xFF111A24), Color(0xFF17242F)),
    Palette("matrix", "Matrix", Color(0xFF00FF41), Color(0xFF141619), Color(0xFF1E2126), Color(0xFF262A30)),
    Palette("amber", "Amber CRT", Color(0xFFFFB000), Color(0xFF14100C), Color(0xFF1E1810), Color(0xFF282016)),
)

const val DEFAULT_PALETTE_ID = "jarvis"

fun paletteById(id: String?): Palette = PALETTES.firstOrNull { it.id == id } ?: PALETTES.first()

/** Die aktive Palette. Wird vor dem ersten Frame gesetzt; Aenderung faerbt die App neu. */
object ThemeState {
    var palette by mutableStateOf(paletteById(DEFAULT_PALETTE_ID))
}

// Getter, keine Werte: als top-level `val` wuerden sie die Farben einmal beim
// Klassen-Init einfrieren und die App auf dem dann aktiven Theme festhalten.
val Accent: Color get() = ThemeState.palette.accent
val Base: Color get() = ThemeState.palette.background
val Surface: Color get() = ThemeState.palette.surface
val SurfaceHi: Color get() = ThemeState.palette.surfaceHi

/** Gedaempfte Tinte, aus dem Akzent abgeleitet — fuer Nebensaechliches.
 *  0.30 statt staerker gedaempft: bei 0.45 lag der Kontrast unter 4.5:1
 *  und Platzhalter waren schlecht lesbar. */
val DimInk: Color get() = Accent.mixWith(Base, 0.30f)

/** Fehler bleiben rot, in jedem Theme. Die eine Farbe, die nicht mitschwimmen darf. */
val ErrRed = Color(0xFFFF5555)

val Mono = FontFamily.Monospace

private fun Color.mixWith(other: Color, fraction: Float): Color = Color(
    red = red + (other.red - red) * fraction,
    green = green + (other.green - green) * fraction,
    blue = blue + (other.blue - blue) * fraction,
    alpha = 1f,
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Base,
            background = Base,
            onBackground = Accent,
            surface = Surface,
            onSurface = Accent,
            surfaceVariant = SurfaceHi,
            onSurfaceVariant = Accent,
            outline = Accent.copy(alpha = 0.4f),
            error = ErrRed,
            onError = Base,
        ),
        typography = Typography().let { t ->
            // Monospace durchgaengig — dieselbe Stimme wie Sanctumd und die
            // Terminal-Homepage.
            t.copy(
                bodyLarge = t.bodyLarge.copy(fontFamily = Mono),
                bodyMedium = t.bodyMedium.copy(fontFamily = Mono),
                bodySmall = t.bodySmall.copy(fontFamily = Mono),
                labelLarge = t.labelLarge.copy(fontFamily = Mono),
                labelMedium = t.labelMedium.copy(fontFamily = Mono),
                titleLarge = t.titleLarge.copy(fontFamily = Mono),
                titleMedium = t.titleMedium.copy(fontFamily = Mono),
            )
        },
        content = content,
    )
}
