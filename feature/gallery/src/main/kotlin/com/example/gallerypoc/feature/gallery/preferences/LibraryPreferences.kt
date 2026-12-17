package com.example.gallerypoc.feature.gallery.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.gallerypoc.feature.gallery.timeline.ColumnCounts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate

data class LibraryPreferenceState(
    val columnCount: Int = ColumnCounts.DEFAULT,
    val hiddenBucketIds: Set<String> = emptySet(),
    val dismissedOnThisDayDate: String? = null,
    val reduceTransparency: Boolean = false,
)

private val Context.libraryPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "library_preferences",
)

/**
 * Small Library settings: column density, hidden album buckets (the P6 Albums UI writes these)
 * and the last dismissed "On this day" date.
 */
class LibraryPreferences(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.libraryPreferencesDataStore)

    val state: Flow<LibraryPreferenceState> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            LibraryPreferenceState(
                columnCount = ColumnCounts.normalize(preferences[COLUMN_COUNT] ?: ColumnCounts.DEFAULT),
                hiddenBucketIds = preferences[HIDDEN_BUCKET_IDS]?.toSet() ?: emptySet(),
                dismissedOnThisDayDate = preferences[DISMISSED_ON_THIS_DAY],
                reduceTransparency = preferences[REDUCE_TRANSPARENCY] ?: false,
            )
        }

    suspend fun setColumnCount(columns: Int) {
        val normalized = ColumnCounts.normalize(columns)
        dataStore.edit { preferences -> preferences[COLUMN_COUNT] = normalized }
    }

    suspend fun setHiddenBucketIds(bucketIds: Set<String>) {
        dataStore.edit { preferences -> preferences[HIDDEN_BUCKET_IDS] = bucketIds }
    }

    suspend fun dismissOnThisDay(today: LocalDate) {
        dataStore.edit { preferences -> preferences[DISMISSED_ON_THIS_DAY] = today.toString() }
    }

    suspend fun clearOnThisDayDismissal() {
        dataStore.edit { preferences -> preferences.remove(DISMISSED_ON_THIS_DAY) }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[REDUCE_TRANSPARENCY] = enabled }
    }

    companion object {
        private val COLUMN_COUNT = intPreferencesKey("column_count")
        private val HIDDEN_BUCKET_IDS = stringSetPreferencesKey("hidden_bucket_ids")
        private val DISMISSED_ON_THIS_DAY = stringPreferencesKey("dismissed_on_this_day_date")
        private val REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
    }
}
