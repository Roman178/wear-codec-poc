package dev.wearcodec.poc

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager

internal object Permissions {
    fun connect(context: Context) = granted(context, Manifest.permission.BLUETOOTH_CONNECT)
    private fun granted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun describe(context: Context) =
        "CONNECT=${connect(context)}\nPRIVILEGED=${granted(context, Manifest.permission.BLUETOOTH_PRIVILEGED)}"

    fun request(activity: Activity) {
        activity.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 10)
    }
}
