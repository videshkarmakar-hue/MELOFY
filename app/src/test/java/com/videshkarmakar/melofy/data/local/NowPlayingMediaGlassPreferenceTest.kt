package com.videshkarmakar.melofy.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.videshkarmakar.melofy.ui.settings.EntryType
import com.videshkarmakar.melofy.ui.settings.SettingsSearchIndex
import com.videshkarmakar.melofy.ui.settings.SettingsTab
import com.videshkarmakar.melofy.ui.settings.getTargetSectionIndex
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NowPlayingMediaGlassPreferenceTest {
    @get:Rule val tmpDir = TemporaryFolder()

    // One store per file: a second DataStore on the same file in one process is refused, and
    // recoverPreferences would turn that into empty prefs. Disk persistence is DataStore's own job.
    @Test fun mediaGlassTogglesWithoutChangingGlobalGlass() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(tmpDir.root, "media_glass.preferences_pb") })
            val prefs = SettingsPreferences(store, mockk<Context>(relaxed = true))
            val theme = ThemePreferences(store)
            assertThat(prefs.settings.first().nowPlayingMediaGlassEnabled).isFalse()

            prefs.setNowPlayingMediaGlassEnabled(true)
            withTimeout(5_000L) { prefs.settings.first { it.nowPlayingMediaGlassEnabled } }
            // Global glass is locked on, so toggling the per-screen glass on
            // must leave it on (unchanged), not turn it off.
            assertThat(theme.prefs.first().liquidGlass).isTrue()

            theme.setLiquidGlass(true)
            prefs.setNowPlayingMediaGlassEnabled(false)
            withTimeout(5_000L) { prefs.settings.first { !it.nowPlayingMediaGlassEnabled } }
            // Global glass is locked on, so first { it.liquidGlass } would
            // return instantly and race the scope teardown below against the
            // still-renaming write. Wait on the stored key instead.
            withTimeout(5_000L) {
                store.data.first {
                    it[booleanPreferencesKey("lw_liquidGlass")] == true &&
                        it[booleanPreferencesKey("lw_now_playing_media_glass_enabled")] == false
                }
            }
            assertThat(theme.prefs.first().liquidGlass).isTrue()
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test fun searchFindsMediaGlassInBackgroundAndColors() {
        val entry = SettingsSearchIndex.allEntries.single { it.id == "now_playing.media_glass" }
        assertThat(entry.parentTab).isEqualTo(SettingsTab.NOW_PLAYING)
        assertThat(entry.section).isEqualTo("Background & Colors")
        assertThat(entry.type).isEqualTo(EntryType.TOGGLE)
        assertThat(getTargetSectionIndex(entry.id)).isEqualTo(0)
    }
}
