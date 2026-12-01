package dev.fisilti.keyboard

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore("settings")

data class Prefs(
    val language: String = "tr",
    val prompt: String = "",
    val silenceGuard: Boolean = false,
    val minDurationMs: Int = 500,
    val minLevel: Int = 1500,
    val historySize: Int = 0,
    val deleteWords: Boolean = true,
    val autoStart: Boolean = false,
)

object Keys {
    val language = stringPreferencesKey("language")
    val prompt = stringPreferencesKey("prompt")
    val silenceGuard = booleanPreferencesKey("silence_guard")
    val minDurationMs = intPreferencesKey("min_duration_ms")
    val minLevel = intPreferencesKey("min_level")
    val historySize = intPreferencesKey("history_size")
    val deleteWords = booleanPreferencesKey("delete_words")
    val autoStart = booleanPreferencesKey("auto_start")
    val apiKey = stringPreferencesKey("api_key")
}

val Context.prefsFlow: Flow<Prefs>
    get() = dataStore.data.map {
        val d = Prefs()
        Prefs(
            language = it[Keys.language] ?: d.language,
            prompt = it[Keys.prompt] ?: d.prompt,
            silenceGuard = it[Keys.silenceGuard] ?: d.silenceGuard,
            minDurationMs = it[Keys.minDurationMs] ?: d.minDurationMs,
            minLevel = it[Keys.minLevel] ?: d.minLevel,
            historySize = it[Keys.historySize] ?: d.historySize,
            deleteWords = it[Keys.deleteWords] ?: d.deleteWords,
            autoStart = it[Keys.autoStart] ?: d.autoStart,
        )
    }

suspend fun <T> Context.setPref(key: Preferences.Key<T>, value: T) {
    dataStore.edit { it[key] = value }
}
