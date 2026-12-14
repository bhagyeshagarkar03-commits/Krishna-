package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ColorMode
import com.example.model.MarginPreset
import com.example.model.PageScaling
import com.example.model.PaperSize
import com.example.model.PrintOrientation
import com.example.model.PrintQuality
import com.example.model.PrintSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canon_print_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val PAPER_SIZE = stringPreferencesKey("paper_size")
        val ORIENTATION = stringPreferencesKey("orientation")
        val COLOR_MODE = stringPreferencesKey("color_mode")
        val QUALITY = stringPreferencesKey("quality")
        val SCALING = stringPreferencesKey("scaling")
        val MARGIN_PRESET = stringPreferencesKey("margin_preset")
        val CUSTOM_MARGIN_MM = floatPreferencesKey("custom_margin_mm")
        val COPIES = intPreferencesKey("copies")
    }

    val settingsFlow: Flow<PrintSettings> = context.settingsDataStore.data.map { prefs ->
        PrintSettings(
            paperSize = prefs[Keys.PAPER_SIZE]?.let { runCatching { PaperSize.valueOf(it) }.getOrNull() }
                ?: PaperSize.A4,
            orientation = prefs[Keys.ORIENTATION]?.let { runCatching { PrintOrientation.valueOf(it) }.getOrNull() }
                ?: PrintOrientation.PORTRAIT,
            colorMode = prefs[Keys.COLOR_MODE]?.let { runCatching { ColorMode.valueOf(it) }.getOrNull() }
                ?: ColorMode.COLOR,
            quality = prefs[Keys.QUALITY]?.let { runCatching { PrintQuality.valueOf(it) }.getOrNull() }
                ?: PrintQuality.STANDARD,
            scaling = prefs[Keys.SCALING]?.let { runCatching { PageScaling.valueOf(it) }.getOrNull() }
                ?: PageScaling.FIT_TO_PAGE,
            marginPreset = prefs[Keys.MARGIN_PRESET]?.let { runCatching { MarginPreset.valueOf(it) }.getOrNull() }
                ?: MarginPreset.STANDARD,
            customMarginMm = prefs[Keys.CUSTOM_MARGIN_MM] ?: 10f,
            copies = (prefs[Keys.COPIES] ?: 1).coerceIn(1, 99)
        )
    }

    suspend fun saveSettings(settings: PrintSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PAPER_SIZE] = settings.paperSize.name
            prefs[Keys.ORIENTATION] = settings.orientation.name
            prefs[Keys.COLOR_MODE] = settings.colorMode.name
            prefs[Keys.QUALITY] = settings.quality.name
            prefs[Keys.SCALING] = settings.scaling.name
            prefs[Keys.MARGIN_PRESET] = settings.marginPreset.name
            prefs[Keys.CUSTOM_MARGIN_MM] = settings.customMarginMm
            prefs[Keys.COPIES] = settings.copies.coerceIn(1, 99)
        }
    }
}
