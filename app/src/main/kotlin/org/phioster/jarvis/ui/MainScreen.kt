package org.phioster.jarvis.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.phioster.jarvis.session.Messung
import org.phioster.jarvis.session.SessionState
import org.phioster.jarvis.session.alsZeile
import org.phioster.jarvis.ui.theme.Accent
import org.phioster.jarvis.ui.theme.Base
import org.phioster.jarvis.ui.theme.DimInk
import org.phioster.jarvis.ui.theme.ErrRed
import org.phioster.jarvis.ui.theme.Mono
import org.phioster.jarvis.ui.theme.Surface

/**
 * Der Zustand IST der Inhalt dieses Bildschirms — deshalb steht er in der Mitte
 * und alles andere ordnet sich unter. Bewusst kein pulsierender Kreis: der
 * Inhalt ist Text, und die App gehoert zur selben Terminal-Familie wie Sanctumd.
 */
@Composable
fun MainScreen(
    state: State<SessionState>,
    onAsk: (String) -> Unit,
    onTalk: () -> Unit,
    onStopListening: () -> Unit,
    onSettings: () -> Unit,
    messung: Messung? = null,
    /** Der Satz des letzten Werkzeugs; bleibt stehen, bis die naechste Frage kommt. */
    ergebnis: String? = null,
) {
    var eingabe by remember { mutableStateOf("") }
    val zustand by state
    // Nach einem Fehlschlag muss der Knopf wieder gehen -- der Fehler steht ja
    // nur da, damit man ihn liest, nicht damit er die App sperrt.
    val bereit = zustand == SessionState.Idle || zustand is SessionState.Failed
    val hoertZu = zustand is SessionState.Listening

    Column(
        modifier = Modifier.fillMaxSize().background(Base)
            .windowInsetsPadding(WindowInsets.systemBars)
            // Die Tastatur schiebt den Inhalt hoch: sonst verdeckt sie die
            // Knoepfe, und zum Senden muesste man sie erst schliessen.
            .imePadding()
            .padding(24.dp),
    ) {
        Kopfzeile(onSettings)

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                // Waehrend ein Ergebnis gesprochen wird, steht es unten schon da --
                // der Statusblock zeigt den Satz dann nicht noch einmal.
                Statusblock(zustand, ohneText = ergebnis != null && zustand is SessionState.Speaking)
                if (ergebnis != null) {
                    Spacer(Modifier.height(24.dp))
                    // Auswaehlbar: Masse will man kopieren koennen.
                    SelectionContainer {
                        Text(
                            ergebnis,
                            color = Accent,
                            fontFamily = Mono,
                            fontSize = 18.sp,
                            lineHeight = 26.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Zeiten der letzten Antwort -- zum Vergleich der Anbieter.
        messung?.let {
            Text(
                it.alsZeile(),
                color = DimInk,
                fontFamily = Mono,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        OutlinedTextField(
            value = eingabe,
            onValueChange = { eingabe = it },
            placeholder = { Text("tippen statt sprechen", color = DimInk, fontFamily = Mono) },
            singleLine = true,
            // Senden geht auch direkt von der Tastatur.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = { if (bereit && eingabe.isNotBlank()) { onAsk(eingabe); eingabe = "" } },
            ),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Mono, color = Accent),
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

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = if (hoertZu) onStopListening else onTalk,
                // Waehrend des Zuhoerens ist der Knopf der einzige Weg, die
                // Aufnahme sofort zu beenden, statt auf die Stille-Erkennung
                // zu warten -- deshalb hier aktiv, nicht nur bei Idle.
                enabled = bereit || hoertZu,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent,
                    contentColor = Base,
                    disabledContainerColor = Accent.copy(alpha = 0.25f),
                    disabledContentColor = Base,
                ),
                modifier = Modifier.weight(2f),
            ) {
                Text(
                    if (hoertZu) "FERTIG" else "SPRECHEN",
                    fontFamily = Mono,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                )
            }

            Button(
                onClick = { if (eingabe.isNotBlank()) { onAsk(eingabe); eingabe = "" } },
                enabled = bereit && eingabe.isNotBlank(),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Surface,
                    contentColor = Accent,
                    disabledContainerColor = Surface,
                    disabledContentColor = DimInk,
                ),
                modifier = Modifier.weight(1f),
            ) { Text("senden", fontFamily = Mono) }
        }
    }
}

@Composable
private fun Kopfzeile(onSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "J.A.R.V.I.S.",
            color = Accent,
            fontFamily = Mono,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp,
        )
        TextButton(onClick = onSettings) {
            Text("einstellungen", color = DimInk, fontFamily = Mono, fontSize = 13.sp)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Accent.copy(alpha = 0.25f)))
}

/**
 * Signaturelement: Zustandsglyphe, Zustandswort und der laufende Text, alles
 * monospace. Der Cursor blinkt nur, solange er zuhoert — sonst waere es
 * Dekoration statt Information.
 */
@Composable
private fun Statusblock(zustand: SessionState, ohneText: Boolean = false) {
    val (glyphe, wort, text) = when (zustand) {
        SessionState.Idle -> Triple("○", "BEREIT", "")
        is SessionState.Listening -> Triple("◉", "HÖRT ZU", zustand.partial)
        SessionState.Thinking -> Triple("◐", "DENKT NACH", "")
        is SessionState.Speaking -> Triple("◆", "SPRICHT", if (ohneText) "" else zustand.sentence)
        is SessionState.Failed -> Triple("✖", "FEHLER", zustand.message)
    }
    val gescheitert = zustand is SessionState.Failed
    val farbe = if (gescheitert) ErrRed else Accent

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(glyphe, color = farbe, fontFamily = Mono, fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text(wort, color = farbe, fontFamily = Mono, fontSize = 13.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(24.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                text,
                color = when {
                    gescheitert -> ErrRed
                    zustand is SessionState.Speaking -> Accent
                    else -> DimInk
                },
                fontFamily = Mono,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (zustand is SessionState.Listening) Cursor()
        }
    }
}

@Composable
private fun Cursor() {
    val blink = rememberInfiniteTransition(label = "cursor")
    val a by blink.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "cursorAlpha",
    )
    Box(
        Modifier.padding(start = 2.dp).width(9.dp).height(20.dp).alpha(a).background(Accent),
    )
}
