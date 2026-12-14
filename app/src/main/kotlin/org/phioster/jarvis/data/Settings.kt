package org.phioster.jarvis.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.phioster.jarvis.brain.BrainConfig
import org.phioster.jarvis.brain.Provider
import org.phioster.jarvis.brain.modelOrDefault

/**
 * Schluessel liegen im Android-Keystore, nie im Repo und nie im Build.
 */
class Settings(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "jarvis-settings",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var provider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString(KEY_PROVIDER, null) ?: "") }
            .getOrDefault(Provider.GROQ)
        set(value) = prefs.edit().putString(KEY_PROVIDER, value.name).apply()

    fun apiKey(p: Provider): String = prefs.getString("key_${p.name}", "").orEmpty()

    fun setApiKey(p: Provider, key: String) {
        prefs.edit().putString("key_${p.name}", key.trim()).apply()
    }

    /** Was der Nutzer eingetragen hat -- leer, solange er nichts eingetragen hat. */
    fun storedModel(p: Provider): String = prefs.getString("model_${p.name}", "").orEmpty()

    /** Leer gelassen heisst: der Standard des Anbieters (siehe [modelOrDefault]). */
    fun model(p: Provider): String = modelOrDefault(storedModel(p), p)

    fun setModel(p: Provider, model: String) {
        prefs.edit().putString("model_${p.name}", model.trim()).apply()
    }

    fun brainConfig(): BrainConfig = BrainConfig(
        provider = provider,
        baseUrl = provider.defaultBaseUrl,
        model = model(provider),
        apiKey = apiKey(provider),
    )

    /** Der vom Nutzer gewaehlte Stimmen-Ordner als Baum-URI, oder null. */
    var stimmOrdner: String?
        get() = prefs.getString(KEY_STIMM_ORDNER, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_STIMM_ORDNER, value.orEmpty()).apply()

    /** Der Wohnort, wie der Nutzer ihn geschrieben hat. Leer = nicht gesetzt. */
    val ort: String get() = prefs.getString(KEY_ORT, "").orEmpty()

    /**
     * Einmal beim Speichern aufgeloest, damit ein Wetterabruf spaeter EIN Aufruf
     * ist und nicht zwei.
     */
    val koordinaten: Pair<Double, Double>?
        get() {
            val b = prefs.getString(KEY_BREITE, null)?.toDoubleOrNull() ?: return null
            val l = prefs.getString(KEY_LAENGE, null)?.toDoubleOrNull() ?: return null
            return b to l
        }

    fun setzeOrt(name: String, breite: Double, laenge: Double) {
        prefs.edit()
            .putString(KEY_ORT, name.trim())
            .putString(KEY_BREITE, breite.toString())
            .putString(KEY_LAENGE, laenge.toString())
            .apply()
    }

    /** Wohnort und Koordinaten wieder entfernen -- alle drei in EINEM edit(). */
    fun loescheOrt() {
        prefs.edit().remove(KEY_ORT).remove(KEY_BREITE).remove(KEY_LAENGE).apply()
    }

    var paletteId: String
        get() = prefs.getString(KEY_PALETTE, null) ?: "jarvis"
        set(value) = prefs.edit().putString(KEY_PALETTE, value).apply()

    private companion object {
        const val KEY_PROVIDER = "provider"
        const val KEY_PALETTE = "palette"
        const val KEY_STIMM_ORDNER = "stimm_ordner"
        const val KEY_ORT = "ort"
        const val KEY_BREITE = "breite"
        const val KEY_LAENGE = "laenge"
    }
}
