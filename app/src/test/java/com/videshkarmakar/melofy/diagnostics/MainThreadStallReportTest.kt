package com.videshkarmakar.melofy.diagnostics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MainThreadStallReportTest {

    private fun frame(cls: String, method: String) = StackTraceElement(cls, method, "F.kt", 1)

    private val stack = arrayOf(
        frame("android.os.MessageQueue", "nativePollOnce"),
        frame("com.videshkarmakar.melofy.playback.MusicPlayer", "refresh"),
        frame("com.videshkarmakar.melofy.MainActivity", "onStop"),
    )

    @Test
    fun exceptionCarriesMainThreadStackAndDuration() {
        val error = MainThreadStallException(5026, stack)
        assertThat(error.stackTrace.toList()).isEqualTo(stack.toList())
        assertThat(error.stalledMillis).isEqualTo(5026)
        assertThat(error.message).isEqualTo("Main thread stalled for 5026ms")
    }

    @Test
    fun fingerprintUsesFirstAppFrame() {
        assertThat(MainThreadStallReport.fingerprint(stack))
            .containsExactly("main-thread-stall", "com.videshkarmakar.melofy.playback.MusicPlayer.refresh").inOrder()
    }

    @Test
    fun fingerprintSkipsWatchdogFrames() {
        val withWatchdog = arrayOf(frame("com.videshkarmakar.melofy.diagnostics.AnrWatchdog", "watch")) + stack
        assertThat(MainThreadStallReport.fingerprint(withWatchdog)[1])
            .isEqualTo("com.videshkarmakar.melofy.playback.MusicPlayer.refresh")
    }

    @Test
    fun fingerprintFallsBackToTopFrameWithoutAppCode() {
        val frameworkOnly = arrayOf(frame("android.os.Binder", "transact"))
        assertThat(MainThreadStallReport.fingerprint(frameworkOnly)[1]).isEqualTo("android.os.Binder.transact")
        assertThat(MainThreadStallReport.fingerprint(emptyArray())[1]).isEqualTo("unknown")
    }
}
