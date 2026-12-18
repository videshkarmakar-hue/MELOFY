package com.videshkarmakar.melofy.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedSettingsPreferenceTest {

    @Test
    fun crossfadeIsLockedOnAtFiveSeconds() = runTest {
        val prefs = SettingsPreferences(MemoryPreferences(), mockk<Context>(relaxed = true))

        val initial = prefs.settings.first()
        assertTrue(initial.crossfadeEnabled)
        assertEquals(5, initial.crossfadeSeconds)

        // Setters keep their signatures for existing callers, but the locked
        // values win over whatever was stored before.
        prefs.setCrossfadeEnabled(false)
        prefs.setCrossfadeSeconds(11)

        val saved = prefs.settings.first()
        assertTrue(saved.crossfadeEnabled)
        assertEquals(5, saved.crossfadeSeconds)
    }

    /** Exercises the real SettingsPreferences mapping/edit code without Android I/O. */
    private class MemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
