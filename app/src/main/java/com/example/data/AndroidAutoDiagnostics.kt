package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

data class AutoDiagnosticsSnapshot(
    val isInstalledFromPlayStore: Boolean = false,
    val installerPackage: String? = null,
    val isAndroidAutoInstalled: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val isBluetoothAudioConnected: Boolean = false,
)

object AndroidAutoDiagnostics {
    const val PLAY_STORE_PACKAGE = "com.android.vending"
    const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"
    const val ADB_INSTALL_COMMAND = "adb install -i \"com.android.vending\" -r app-debug.apk"

    fun inspect(context: Context): AutoDiagnosticsSnapshot {
        val installer = readInstallerPackage(context)
        val hasBtPerm = hasBluetoothConnectPermission(context)
        return AutoDiagnosticsSnapshot(
            isInstalledFromPlayStore = installer == PLAY_STORE_PACKAGE,
            installerPackage = installer,
            isAndroidAutoInstalled = isPackageInstalled(context, ANDROID_AUTO_PACKAGE),
            hasBluetoothPermission = hasBtPerm,
            isBluetoothAudioConnected = if (hasBtPerm) isBluetoothDeviceConnected(context) else false,
        )
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @Suppress("DEPRECATION")
    private fun readInstallerPackage(context: Context): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun isBluetoothDeviceConnected(context: Context): Boolean {
        return runCatching {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = btManager?.adapter ?: return false
            if (!adapter.isEnabled) return false
            val headsetState = adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
            val a2dpState = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
            headsetState == BluetoothProfile.STATE_CONNECTED ||
                a2dpState == BluetoothProfile.STATE_CONNECTED
        }.getOrDefault(false)
    }

    fun openAndroidAutoSettings(context: Context) {
        val candidates = listOf(
            Intent("com.google.android.gms.car.SETTING_ACTIVITY").apply {
                setPackage(ANDROID_AUTO_PACKAGE)
            },
            context.packageManager.getLaunchIntentForPackage(ANDROID_AUTO_PACKAGE),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:$ANDROID_AUTO_PACKAGE")
            },
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
        )
        for (intent in candidates) {
            if (intent == null) continue
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return
        }
    }
}
