package com.example.uwbtest.presentation.util

import com.example.uwbtest.R
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.UnavailableReason
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ReasonMessagesTest {

    @Test
    fun `session failure codes map to their own text and keep the code`() {
        val expected = mapOf(
            0 to R.string.failure_unknown,
            1 to R.string.failure_stopped_by_request,
            3 to R.string.failure_system_policy,
            99 to R.string.failure_generic,
        )

        expected.forEach { (code, resId) ->
            assertThat(FailureReason.SessionFailure(code).toUiMessage())
                .isEqualTo(UiMessage(resId, listOf(code)))
        }
    }

    @Test
    fun `exception details are passed through`() {
        assertThat(FailureReason.RangingError("boom").toUiMessage())
            .isEqualTo(UiMessage(R.string.error_ranging, listOf("boom")))
        assertThat(UnavailableReason.Unexpected("boom").toUiMessage())
            .isEqualTo(UiMessage(R.string.error_unexpected, listOf("boom")))
    }

    @Test
    fun `missing exception detail is not shown as null`() {
        assertThat(UnavailableReason.DisabledBySystem(null).toUiMessage().args).containsExactly("—")
    }
}
