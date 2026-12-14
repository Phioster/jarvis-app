package org.phioster.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.phioster.jarvis.brain.Provider
import org.phioster.jarvis.data.Settings
import org.phioster.jarvis.tts.StimmStatus
import org.phioster.jarvis.ui.theme.Accent
import org.phioster.jarvis.ui.theme.Base
import org.phioster.jarvis.ui.theme.DimInk
import org.phioster.jarvis.ui.theme.Mono
import org.phioster.jarvis.ui.theme.PALETTES
import org.phioster.jarvis.ui.theme.Surface
import org.phioster.jarvis.ui.theme.ThemeState
import org.phioster.jarvis.ui.theme.paletteById

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: Settings,
    stimmStatus: StimmStatus?,
    onOrdnerWaehlen: () -> Unit,
    onNeuEinlesen: () -> Unit,
    onBack: () -> Unit,
) {
    var provider by remember { mutableStateOf(settings.provider) }
    var key by remember { mutableStateOf(settings.apiKey(provider)) }
    var modell by remember { mutableStateOf(settings.storedModel(provider)) }
    var paletteId by remember { mutableStateOf(settings.paletteId) }

    Column(
        modifier = Modifier.fillMaxSize().background(Base)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            "EINSTELLUNGEN",
            color = Accent,
            fontFamily = Mono,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Accent.copy(alpha = 0.25f)))

        Abschnitt("backend")
        // FlowRow: drei Anbieter passen auf schmalen Bildschirmen nicht in eine Zeile.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Provider.entries.forEach { p ->
                Chip(text = p.label, gewaehlt = provider == p) {
                    settings.setApiKey(provider, key)
                    settings.setModel(provider, modell)
                    provider = p
                    settings.provider = p
                    key = settings.apiKey(p)
                    modell = settings.storedModel(p)
                }
            }
        }

        Abschnitt("schlüssel für ${provider.label}")
        Feld(wert = key, platzhalter = "noch keiner hinterlegt") { key = it }

        Abschnitt("modell")
        Feld(wert = modell, platzhalter = provider.defaultModel) { modell = it }

        Abschnitt("farben")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PALETTES.forEach { p ->
                Chip(text = p.label, gewaehlt = paletteId == p.id) {
                    paletteId = p.id
                    settings.paletteId = p.id
                    ThemeState.palette = paletteById(p.id)
                }
            }
        }

        Abschnitt("stimme")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip(text = "ordner wählen", gewaehlt = false, onClick = onOrdnerWaehlen)
            Chip(text = "neu einlesen", gewaehlt = false, onClick = onNeuEinlesen)
        }
        Text(
            stimmZeile(stimmStatus),
            color = if (stimmStatus is StimmStatus.Aktiv && stimmStatus.hinweis == null) Accent else DimInk,
            fontFamily = Mono,
            fontSize = 12.sp,
        )

        Spacer(Modifier.weight(1f))

        Button(
            onClick = {
                settings.setApiKey(provider, key)
                settings.setModel(provider, modell)
                onBack()
            },
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Base),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("SPEICHERN", fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 2.sp) }
    }
}

/** Was unter „stimme" steht: die aktive Stimme oder der Grund, warum keine geladen ist. */
private fun stimmZeile(status: StimmStatus?): String = when (status) {
    null -> "wird geprüft …"
    is StimmStatus.Aktiv -> listOfNotNull("aktiv: ${status.name}", status.hinweis).joinToString("\n")
    is StimmStatus.Keine -> "${status.grund}\nEs spricht die Systemstimme."
}

/**
 * Ein Textfeld im Hausstil. Leer gelassen gilt der Platzhalter als das, was
 * ohnehin passiert -- beim Modell also der Standard des Anbieters.
 */
@Composable
private fun Feld(wert: String, platzhalter: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = wert,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(platzhalter, color = DimInk, fontFamily = Mono) },
        textStyle = TextStyle(fontFamily = Mono, color = Accent, fontSize = 14.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Accent,
            unfocusedTextColor = Accent,
            focusedContainerColor = Surface,
            unfocusedContainerColor = Surface,
            cursorColor = Accent,
            focusedBorderColor = Accent,
            unfocusedBorderColor = Accent.copy(alpha = 0.35f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Abschnitt(titel: String) {
    Text(titel, color = DimInk, fontFamily = Mono, fontSize = 12.sp, letterSpacing = 2.sp)
}

/** Gefuellt, wenn gewaehlt — der Akzent ist die Tinte, der Hintergrund wird zur Tinte darauf. */
@Composable
private fun Chip(text: String, gewaehlt: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (gewaehlt) Accent else Surface, RoundedCornerShape(4.dp))
            .border(1.dp, if (gewaehlt) Accent else Accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (gewaehlt) Base else Accent, fontFamily = Mono, fontSize = 14.sp)
    }
}
