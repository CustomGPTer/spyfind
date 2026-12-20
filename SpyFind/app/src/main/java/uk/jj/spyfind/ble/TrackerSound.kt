// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Asks a separated tracker to play its sound, using the non-owner sound commands
 * that trackers expose so people can find one that is following them:
 *  - Apple Find My accessories (AirTag) - Apple's sound characteristic.
 *  - Trackers following the cross-platform unwanted-tracking standard (Google Find Hub tags).
 */
@SuppressLint("MissingPermission")
object TrackerSound {
    private val APPLE_SVC = UUID.fromString("7DFC9000-7D1C-4951-86AA-8D9728F8D66C")
    private val APPLE_CHR = UUID.fromString("7DFC9001-7D1C-4951-86AA-8D9728F8D66C")
    private val DULT_SVC = UUID.fromString("15190001-12F4-C226-88ED-2AC5579F2A85")
    private val DULT_CHR = UUID.fromString("8E0C0001-1D68-FB92-BF61-48377421680E")

    suspend fun play(ctx: Context, device: BluetoothDevice): Result<Unit> {
        val done = CompletableDeferred<Result<Unit>>()
        var gattRef: BluetoothGatt? = null
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) gatt.discoverServices()
                else if (newState == BluetoothProfile.STATE_DISCONNECTED && !done.isCompleted)
                    done.complete(Result.failure(IllegalStateException("The tracker didn't accept a connection. Move closer and try again.")))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                val apple = gatt.getService(APPLE_SVC)?.getCharacteristic(APPLE_CHR)
                val dult = gatt.getService(DULT_SVC)?.getCharacteristic(DULT_CHR)
                val ok = when {
                    apple != null -> write(gatt, apple, byteArrayOf(0xAF.toByte()))
                    dult != null -> write(gatt, dult, byteArrayOf(0x00, 0x03)) // Sound_Start opcode 0x0300, little-endian
                    else -> { done.complete(Result.failure(UnsupportedOperationException("This tracker doesn't let other people play its sound."))); false }
                }
                if (!ok && !done.isCompleted) done.complete(Result.failure(IllegalStateException("The sound command couldn't be sent.")))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                done.complete(if (status == BluetoothGatt.GATT_SUCCESS) Result.success(Unit)
                else Result.failure(IllegalStateException("The tracker refused the sound request.")))
            }
        }
        return try {
            gattRef = device.connectGatt(ctx.applicationContext, false, cb, BluetoothDevice.TRANSPORT_LE)
            withTimeoutOrNull(20_000) { done.await() }
                ?: Result.failure(IllegalStateException("No answer from the tracker. Move closer and try again."))
        } catch (e: SecurityException) {
            Result.failure(e)
        } finally {
            runCatching { gattRef?.disconnect(); gattRef?.close() }
        }
    }

    private fun write(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        return if (Build.VERSION.SDK_INT >= 33) {
            gatt.writeCharacteristic(c, value, type) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { c.writeType = type; c.value = value; gatt.writeCharacteristic(c) }
        }
    }
}
