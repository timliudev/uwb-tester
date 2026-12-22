package com.example.uwbtest.presentation.util

import com.example.uwbtest.R
import com.example.uwbtest.domain.model.FailureReason
import com.example.uwbtest.domain.model.UnavailableReason

private const val NO_DETAIL = "—"

fun FailureReason.toUiMessage(): UiMessage = when (this) {
    FailureReason.SessionExpired -> UiMessage(R.string.error_session_expired)
    FailureReason.MissingOobParams -> UiMessage(R.string.error_missing_oob_params)
    FailureReason.PermissionNotGranted -> UiMessage(R.string.error_permission_not_granted)
    is FailureReason.RangingError -> UiMessage(R.string.error_ranging, listOf(detail ?: NO_DETAIL))
    is FailureReason.SessionFailure -> UiMessage(sessionFailureRes(code), listOf(code))
}

// RangingResultFailure reason codes (from AOSP sources; androidx exposes no named constants):
// 0 = UNKNOWN, 1 = STOPPED_BY_REQUEST, 3 = STOPPED_BY_SYSTEM_POLICY (e.g. country code lock).
private fun sessionFailureRes(code: Int) = when (code) {
    0 -> R.string.failure_unknown
    1 -> R.string.failure_stopped_by_request
    3 -> R.string.failure_system_policy
    else -> R.string.failure_generic
}

fun UnavailableReason.toUiMessage(): UiMessage = when (this) {
    UnavailableReason.NoHardware -> UiMessage(R.string.unavailable_no_hardware)
    UnavailableReason.SoftwareUnavailable -> UiMessage(R.string.unavailable_software)
    UnavailableReason.PermissionNotGranted -> UiMessage(R.string.error_permission_not_granted)
    is UnavailableReason.DisabledBySystem ->
        UiMessage(R.string.unavailable_disabled, listOf(detail ?: NO_DETAIL))
    is UnavailableReason.Unexpected ->
        UiMessage(R.string.error_unexpected, listOf(detail ?: NO_DETAIL))
}
