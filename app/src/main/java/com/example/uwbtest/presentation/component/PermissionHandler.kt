package com.example.uwbtest.presentation.component

import android.Manifest
import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private const val PERMISSION_PREFS = "permissions"
private const val KEY_UWB_RATIONALE_SEEN = "uwb_ranging_rationale_seen"

/**
 * 同時申請 UWB_RANGING 與 POST_NOTIFICATIONS 執行期權限。
 *
 * - [onGranted] 在 UWB_RANGING 已授予時呼叫（通知權限為 best-effort，不影響測距）。
 * - [onDenied]  在 UWB_RANGING 被拒絕時呼叫；permanentlyDenied 為 true 表示系統不會再顯示對話框。
 *
 * 首次進入畫面時自動申請一次；回傳的函式可再次申請（Retry）。
 */
@Composable
fun rememberPermissionRequester(
    onGranted: () -> Unit,
    onDenied: (permanentlyDenied: Boolean) -> Unit,
): () -> Unit {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val tracker = remember(context) {
        val prefs = context.getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE)
        PermanentDenialTracker(
            wasRationaleSeen = { prefs.getBoolean(KEY_UWB_RATIONALE_SEEN, false) },
            setRationaleSeen = { prefs.edit().putBoolean(KEY_UWB_RATIONALE_SEEN, it).apply() },
        )
    }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { results ->
            if (results[Manifest.permission.UWB_RANGING] == true) {
                tracker.onGranted()
                onGranted()
            } else {
                val rationale =
                    activity?.shouldShowRequestPermissionRationale(Manifest.permission.UWB_RANGING)
                // An empty map means the request was interrupted, not answered.
                onDenied(
                    results.isNotEmpty() && rationale != null && tracker.isPermanentlyDenied(rationale),
                )
            }
        },
    )

    val request = remember(launcher) {
        {
            activity?.let {
                tracker.observe(it.shouldShowRequestPermissionRationale(Manifest.permission.UWB_RANGING))
            }
            launcher.launch(
                arrayOf(Manifest.permission.UWB_RANGING, Manifest.permission.POST_NOTIFICATIONS),
            )
        }
    }

    LaunchedEffect(Unit) { request() }

    return request
}
