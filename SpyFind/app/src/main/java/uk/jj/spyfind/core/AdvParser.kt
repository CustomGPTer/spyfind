// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

/**
 * Parsed Bluetooth LE advertisement. Built from the raw advertising bytes so the
 * same code runs in unit tests and on the phone.
 */
class AdvData(
    val localName: String?,
    val txPower: Int?,
    val manufacturer: Map<Int, ByteArray>,
    val serviceUuids16: Set<Int>,
    val serviceUuids128: Set<String>,
    val serviceData16: Map<Int, ByteArray>,
    val appearance: Int?,
    val flags: Int?
) {
    companion object {
        val EMPTY = AdvData(null, null, emptyMap(), emptySet(), emptySet(), emptyMap(), null, null)
    }
}

object AdvParser {

    fun parse(bytes: ByteArray?): AdvData {
        if (bytes == null || bytes.isEmpty()) return AdvData.EMPTY
        var name: String? = null
        var tx: Int? = null
        val manufacturer = LinkedHashMap<Int, ByteArray>()
        val uuids16 = LinkedHashSet<Int>()
        val uuids128 = LinkedHashSet<String>()
        val serviceData = LinkedHashMap<Int, ByteArray>()
        var appearance: Int? = null
        var flags: Int? = null

        var i = 0
        while (i < bytes.size) {
            val len = bytes[i].toInt() and 0xFF
            if (len == 0) break
            if (i + len >= bytes.size) break // truncated structure
            val type = bytes[i + 1].toInt() and 0xFF
            val data = bytes.copyOfRange(i + 2, i + 1 + len)
            when (type) {
                0x01 -> flags = data.firstOrNull()?.toInt()?.and(0xFF)
                0x02, 0x03 -> {
                    var j = 0
                    while (j + 1 < data.size) {
                        uuids16 += le16(data, j); j += 2
                    }
                }
                0x06, 0x07 -> {
                    var j = 0
                    while (j + 15 < data.size) {
                        uuids128 += uuid128(data, j); j += 16
                    }
                }
                0x08, 0x09 -> {
                    val s = data.toString(Charsets.UTF_8).trim { it <= ' ' || it == '\u0000' }
                    if (s.isNotEmpty() && (type == 0x09 || name == null)) name = s
                }
                0x0A -> tx = data.firstOrNull()?.toInt()
                0x16 -> if (data.size >= 2) serviceData[le16(data, 0)] = data.copyOfRange(2, data.size)
                0x19 -> if (data.size >= 2) appearance = le16(data, 0)
                0xFF -> if (data.size >= 2) manufacturer[le16(data, 0)] = data.copyOfRange(2, data.size)
            }
            i += len + 1
        }
        return AdvData(name, tx, manufacturer, uuids16, uuids128, serviceData, appearance, flags)
    }

    fun le16(b: ByteArray, off: Int): Int = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun uuid128(b: ByteArray, off: Int): String {
        val r = ByteArray(16) { b[off + 15 - it] }
        val hex = r.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }
}
