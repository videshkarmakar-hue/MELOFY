package com.videshkarmakar.melofy.data.credit

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class DeveloperCreditLogicTest {

    @Test
    fun `never shown passes the cooldown`() {
        assertThat(creditCooldownPassed(0L, 1_000L)).isTrue()
    }

    @Test
    fun `exactly one cooldown later passes`() {
        assertThat(creditCooldownPassed(1_000L, 1_000L + CREDIT_COOLDOWN_MS)).isTrue()
    }

    @Test
    fun `one millisecond early does not pass`() {
        assertThat(creditCooldownPassed(1_000L, 1_000L + CREDIT_COOLDOWN_MS - 1L)).isFalse()
    }

    @Test
    fun `random delay stays inside the window`() {
        val random = Random(42)
        repeat(200) {
            assertThat(nextCreditDelayMs(random))
                .isIn(CREDIT_MIN_DELAY_MS..CREDIT_MAX_DELAY_MS)
        }
    }
}
