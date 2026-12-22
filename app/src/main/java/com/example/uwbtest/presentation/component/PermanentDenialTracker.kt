package com.example.uwbtest.presentation.component

/**
 * Tells "don't ask again" apart from a dismissed dialog. `shouldShowRequestPermissionRationale` is
 * false in both cases before the first real denial, so a false value only counts as permanent once
 * it has been true. That sighting is persisted to survive recreation and process restarts.
 */
internal class PermanentDenialTracker(
    private val wasRationaleSeen: () -> Boolean,
    private val setRationaleSeen: (Boolean) -> Unit,
) {
    /** Call with the current rationale flag before requesting and after a denial. */
    fun observe(rationale: Boolean) {
        if (rationale) setRationaleSeen(true)
    }

    fun isPermanentlyDenied(rationaleNow: Boolean): Boolean {
        observe(rationaleNow)
        return !rationaleNow && wasRationaleSeen()
    }

    /** A grant starts over: after a later revocation the system asks again from scratch. */
    fun onGranted() = setRationaleSeen(false)
}
