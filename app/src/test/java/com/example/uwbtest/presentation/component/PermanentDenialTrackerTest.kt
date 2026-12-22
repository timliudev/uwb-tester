package com.example.uwbtest.presentation.component

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PermanentDenialTrackerTest {

    private var stored = false

    /** A new instance stands for a recreated screen or process; only [stored] survives. */
    private fun tracker() = PermanentDenialTracker({ stored }, { stored = it })

    @Test
    fun `dismissing the first dialog is not permanent`() {
        tracker().observe(false)

        assertThat(tracker().isPermanentlyDenied(rationaleNow = false)).isFalse()
    }

    @Test
    fun `first denial is not permanent`() {
        assertThat(tracker().isPermanentlyDenied(rationaleNow = true)).isFalse()
    }

    @Test
    fun `dont ask again after a first denial is permanent, also after a restart`() {
        tracker().isPermanentlyDenied(rationaleNow = true)

        assertThat(tracker().isPermanentlyDenied(rationaleNow = false)).isTrue()
        assertThat(tracker().isPermanentlyDenied(rationaleNow = false)).isTrue()
    }

    @Test
    fun `rationale seen before requesting counts`() {
        tracker().observe(true)

        assertThat(tracker().isPermanentlyDenied(rationaleNow = false)).isTrue()
    }

    @Test
    fun `a grant forgets the earlier denial`() {
        tracker().isPermanentlyDenied(rationaleNow = true)
        tracker().onGranted()

        assertThat(tracker().isPermanentlyDenied(rationaleNow = false)).isFalse()
    }
}
