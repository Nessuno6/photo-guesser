package com.deang.photoguesser.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

val NearbyPermissions: Array<String> = buildList {
    add(Manifest.permission.BLUETOOTH_SCAN)
    add(Manifest.permission.BLUETOOTH_ADVERTISE)
    add(Manifest.permission.BLUETOOTH_CONNECT)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    else add(Manifest.permission.ACCESS_FINE_LOCATION)
    // Android 17 (API 37): local network access is a runtime permission and Nearby Connections requires it.
    if (Build.VERSION.SDK_INT >= 37) add("android.permission.ACCESS_LOCAL_NETWORK")
}.toTypedArray()

val MediaPermissions: Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.READ_MEDIA_IMAGES) else add(Manifest.permission.READ_EXTERNAL_STORAGE)
    if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    add(Manifest.permission.ACCESS_MEDIA_LOCATION)
}.toTypedArray()

/**
 * Returns a function that asks for [permissions] (if needed) and then runs the action.
 * [required] = permissions without which the action can't work (others are "nice to have").
 */
@Composable
fun rememberPermissionGate(
    permissions: Array<String>,
    required: Set<String> = permissions.toSet(),
    deniedMessage: String,
): ((() -> Unit) -> Unit) {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<() -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val ok = required.all { p -> result[p] == true || ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED }
        if (ok) pending[0]?.invoke() else Toast.makeText(context, deniedMessage, Toast.LENGTH_LONG).show()
        pending[0] = null
    }
    return remember(launcher) {
        { action ->
            val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) action() else { pending[0] = action; launcher.launch(missing.toTypedArray()) }
        }
    }
}

/** Media: works with full access or Android 14 "selected photos" access. */
@Composable
fun rememberMediaGate(): ((() -> Unit) -> Unit) {
    val needed = if (Build.VERSION.SDK_INT >= 34) emptySet() else setOf(MediaPermissions.first())
    return rememberPermissionGate(MediaPermissions, needed, "Photo access is needed to read your gallery.")
}

@Composable
fun rememberNearbyGate(): ((() -> Unit) -> Unit) =
    rememberPermissionGate(NearbyPermissions, deniedMessage = "\"Nearby devices\" permission is needed to connect phone and tablet.")
