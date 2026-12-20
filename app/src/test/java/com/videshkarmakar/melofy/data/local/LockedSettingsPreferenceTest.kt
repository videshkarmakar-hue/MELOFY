package com.videshkarmakar.melofy.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedSettingsPreferenceTest {

    @Test
    fun crossfadeDefaultsOnAtFiveSeconds_andUserChangesPersist() = runBlocking {
        val prefs = SettingsPreferences(MemoryPreferences(), mockk<Context>(relaxed = true))

        val initial = prefs.settings.first()
        assertTrue(initial.crossfadeEnabled)
        assertEquals(5, initial.crossfadeSeconds)

        prefs.setCrossfadeEnabled(false)
        prefs.setCrossfadeSeconds(11)

        // settings is shared on Dispatchers.Default: wait for the write to land.
        val saved = withTimeout(5_000L) {
            prefs.settings.first { !it.crossfadeEnabled && it.crossfadeSeconds == 11 }
        }
        assertEquals(11, saved.crossfadeSeconds)

        // Duration stays inside the slider range no matter what is stored.
        prefs.setCrossfadeEnabled(true)
        prefs.setCrossfadeSeconds(99)
        val clamped = withTimeout(5_000L) {
            prefs.settings.first { it.crossfadeEnabled && it.crossfadeSeconds == 12 }
        }
        assertEquals(12, clamped.crossfadeSeconds)
    }

    @Test
    fun cellularDefaultsToHiResLossless() = runBlocking {
        val prefs = SettingsPreferences(MemoryPreferences(), mockk<Context>(relaxed = true))

        val initial = withTimeout(5_000L) { prefs.settings.first { it.cellularStreamingQuality == 27 } }
        assertEquals(27, initial.cellularStreamingQuality)

        prefs.setCellularStreamingQuality(5)
        val saved = withTimeout(5_000L) { prefs.settings.first { it.cellularStreamingQuality == 5 } }
        assertEquals(5, saved.cellularStreamingQuality)
    }

    /** Exercises the real SettingsPreferences mapping/edit code without Android I/O. */
    private class MemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
