package com.example.uwbtest.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class UwbCapabilityStoreTest {

    @Test
    fun `lastCapability is initially null`() {
        assertThat(UwbCapabilityStore().lastCapability).isNull()
    }

    @Test
    fun `stores and overwrites capability`() {
        val store = UwbCapabilityStore()
        val first = UwbCapability(hardwarePresent = true, isAvailable = true)
        val second = UwbCapability(hardwarePresent = true, isAvailable = false, unavailableReason = UnavailableReason.SoftwareUnavailable)

        store.lastCapability = first
        assertThat(store.lastCapability).isSameInstanceAs(first)
        store.lastCapability = second
        assertThat(store.lastCapability).isSameInstanceAs(second)
        store.lastCapability = null
        assertThat(store.lastCapability).isNull()
    }

    @Test
    fun `instances do not share state`() {
        val a = UwbCapabilityStore()
        val b = UwbCapabilityStore()
        a.lastCapability = UwbCapability(hardwarePresent = true, isAvailable = true)
        assertThat(b.lastCapability).isNull()
    }
}
