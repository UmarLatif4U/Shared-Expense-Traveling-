package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "friends_wallet_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

class PreferencesManager(context: Context) {
    private val appContext = context.applicationContext

    private val keySelectedGroupId = stringPreferencesKey("selected_group_id")
    private val keyThemeMode = stringPreferencesKey("theme_mode")

    val selectedGroupId: Flow<String?> = appContext.dataStore.data.map { prefs ->
        prefs[keySelectedGroupId]?.takeIf { it.isNotBlank() }
    }

    val themeMode: Flow<ThemeMode> = appContext.dataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[keyThemeMode])
    }

    suspend fun setSelectedGroupId(groupId: String) {
        appContext.dataStore.edit { prefs ->
            prefs[keySelectedGroupId] = groupId
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        appContext.dataStore.edit { prefs ->
            prefs[keyThemeMode] = mode.name
        }
    }
}
