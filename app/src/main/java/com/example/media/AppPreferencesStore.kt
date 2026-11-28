package com.example.media

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "video_splitter_prefs"
)

class AppPreferencesStore(private val context: Context) {

    private val keyHasSeenIntro = booleanPreferencesKey("has_seen_intro")

    val hasSeenIntro: Flow<Boolean> = context.appPrefsDataStore.data.map { prefs ->
        prefs[keyHasSeenIntro] ?: false
    }

    suspend fun markIntroSeen() {
        context.appPrefsDataStore.edit { prefs ->
            prefs[keyHasSeenIntro] = true
        }
    }
}
