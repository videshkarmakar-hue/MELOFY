package com.videshkarmakar.melofy.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GreetingPreferenceTest {

    @get:Rule
    val tmpDir = TemporaryFolder()

    @Test
    fun greetingSeen_defaultsToFalse_andPersistsOnceSeen() = runBlocking {
        val dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tmpDir.root, "greeting_prefs.preferences_pb") },
            )
            val prefs = SessionPreferences(dataStore, dsScope)

            // null before the first DataStore emission, then false on a fresh install.
            assertThat(withTimeout(5_000L) { prefs.greetingSeen.first { it != null } }).isFalse()

            prefs.setGreetingSeen(true)

            assertThat(withTimeout(5_000L) { prefs.greetingSeen.first { it == true } }).isTrue()
        } finally {
            dsScope.cancel()
        }
    }
}
