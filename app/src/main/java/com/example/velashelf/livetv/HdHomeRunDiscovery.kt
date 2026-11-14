package com.example.velashelf.livetv

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * HDHomeRun discovery via the SiliconDust UDP protocol on port 65001.
 *
 * Packet: [type u16 BE][payload length u16 BE][TLV payload][CRC32 LE].
 * Request type 0x0002 with device-type and device-id wildcards; replies are type 0x0003.
 */
object HdHomeRunDiscovery {

    private const val TAG = "HdHomeRunDiscovery"
    private const val PORT = 65001
    private const val TYPE_DISCOVER_REQ = 0x0002
    private const val TYPE_DISCOVER_RPY = 0x0003
    private const val TAG_DEVICE_TYPE = 0x01
    private const val TAG_DEVICE_ID = 0x02
    private const val DEVICE_TYPE_TUNER = 0x00000001L
    private const val WILDCARD = 0xFFFFFFFFL

    suspend fun discover(timeoutMs: Long = 2500): List<Tuner> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Tuner>()
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 300
                val request = buildRequest()
                val targets = (broadcastAddresses() + InetAddress.getByName("255.255.255.255")).distinct()
                // Send twice; UDP broadcast is lossy on busy Wi-Fi.
                repeat(2) {
                    for (target in targets) {
                        runCatching { socket.send(DatagramPacket(request, request.size, target, PORT)) }
                            .onFailure { Log.d(TAG, "send to $target failed: ${it.message}") }
                    }
                }
                val deadline = SystemClock.elapsedRealtime() + timeoutMs
                val buffer = ByteArray(2048)
                while (SystemClock.elapsedRealtime() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val reply = parseReply(packet.data, packet.length) ?: continue
                    if (reply.deviceType != null && reply.deviceType != DEVICE_TYPE_TUNER) continue
                    val ip = packet.address?.hostAddress ?: continue
                    found[ip] = Tuner(ip = ip, deviceId = reply.deviceId, discovered = true)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "discovery failed", e)
        }
        found.values.toList()
    }

    private fun buildRequest(): ByteArray {
        val payload = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).apply {
            put(TAG_DEVICE_TYPE.toByte()); put(4.toByte()); putInt(WILDCARD.toInt())
            put(TAG_DEVICE_ID.toByte()); put(4.toByte()); putInt(WILDCARD.toInt())
        }.array()
        val body = ByteBuffer.allocate(4 + payload.size).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(TYPE_DISCOVER_REQ.toShort())
            putShort(payload.size.toShort())
            put(payload)
        }.array()
        val crc = CRC32().apply { update(body) }.value
        return ByteBuffer.allocate(body.size + 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(body)
            putInt(crc.toInt())
        }.array()
    }

    private class Reply(val deviceType: Long?, val deviceId: String?)

    private fun parseReply(data: ByteArray, length: Int): Reply? {
        if (length < 8) return null
        val buf = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
        val type = buf.short.toInt() and 0xFFFF
        if (type != TYPE_DISCOVER_RPY) return null
        val payloadLen = buf.short.toInt() and 0xFFFF
        val end = (4 + payloadLen).coerceAtMost(length - 4)
        var deviceType: Long? = null
        var deviceId: String? = null
        while (buf.position() + 2 <= end) {
            val tag = buf.get().toInt() and 0xFF
            var len = buf.get().toInt() and 0xFF
            if (len and 0x80 != 0) {
                if (buf.position() >= end) break
                len = (len and 0x7F) or ((buf.get().toInt() and 0xFF) shl 7)
            }
            if (buf.position() + len > end) break
            when {
                tag == TAG_DEVICE_TYPE && len == 4 -> deviceType = buf.int.toLong() and 0xFFFFFFFFL
                tag == TAG_DEVICE_ID && len == 4 -> deviceId = "%08X".format(buf.int)
                else -> buf.position(buf.position() + len)
            }
        }
        return Reply(deviceType, deviceId)
    }

    private fun broadcastAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast }
    }.getOrDefault(emptyList())
}
