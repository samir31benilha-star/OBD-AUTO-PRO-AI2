package com.obdautopro.ai.permissions

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat

object PermissionManager {

    fun requiredBluetoothClassicPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            // BLUETOOTH and BLUETOOTH_ADMIN are normal install-time permissions on API <= 30
            emptyList()
        }
    }

    fun requiredBluetoothScanPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            // Android 8.0 - 11 requires Location permission for BLE scanning
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun requiredBleConnectPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasPermissions(context: Context, permissions: List<String>): Boolean {
        return permissions.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun missingPermissions(context: Context, permissions: List<String>): List<String> {
        return permissions.filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    fun isLocationEnabledForLegacyBleScan(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return true
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return locationManager.isLocationEnabled
    }

    fun permissionExplanationText(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "Nearby Devices (Bluetooth Scan & Connect) permission is required to discover and communicate with Bluetooth Classic and BLE OBD-II adapters."
        } else {
            "Location permission is required by Android 8–11 to discover Bluetooth Low Energy (BLE) OBD-II adapters."
        }
    }
}
