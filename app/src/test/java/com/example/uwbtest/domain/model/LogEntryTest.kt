package com.example.uwbtest.domain.model

import android.util.Log
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LogEntryTest {

    @Test
    fun `throwable defaults to null`() {
        val entry = LogEntry(1L, Log.INFO, "T", "m")
        assertThat(entry.throwable).isNull()
    }

    @Test
    fun `equal entries are equal and copy changes field`() {
        val a = LogEntry(1L, Log.INFO, "T", "m")
        val b = LogEntry(1L, Log.INFO, "T", "m")
        assertThat(a).isEqualTo(b)
        assertThat(a.hashCode()).isEqualTo(b.hashCode())
        assertThat(a.copy(message = "x")).isNotEqualTo(a)
    }

    @Test
    fun `holds throwable reference`() {
        val err = RuntimeException("boom")
        assertThat(LogEntry(2L, Log.ERROR, "T", "m", err).throwable).isSameInstanceAs(err)
    }
}
