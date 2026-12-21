package com.example.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale

/**
 * Pure Kotlin codec for the Generalplus GPCV4247 "GPSOCKET" binary TCP protocol (Port 8081).
 *
 * Frame format (little-endian):
 *   Bytes 0..7   : Magic ASCII "GPSOCKET" (47 50 53 4F 43 4B 45 54)
 *   Bytes 8..9   : Type (uint16 LE)  -> 0x0001 CMD, 0x0002 ACK, 0x0003 NAK
 *   Byte  10     : Mode (uint8)      -> 0x00 General, 0x01 Record, 0x02 Capture, 0x03 Playback, 0x04 Menu
 *   Byte  11     : CmdID (uint8)
 *   Bytes 12..13 : PayloadLen (uint16 LE) — omitted only on zero-payload legacy frames
 *   Bytes 14..N  : Payload bytes
 */
object GpSocketCodec {

    val MAGIC: ByteArray = "GPSOCKET".toByteArray(StandardCharsets.US_ASCII)
    const val HEADER_SIZE_MIN = 12
    const val HEADER_SIZE_FULL = 14

    // Packet Types
    const val TYPE_CMD: Int = 0x0001
    const val TYPE_ACK: Int = 0x0002
    const val TYPE_NAK: Int = 0x0003

    // Modes
    const val MODE_GENERAL: Int = 0x00
    const val MODE_RECORD: Int = 0x01
    const val MODE_CAPTURE: Int = 0x02
    const val MODE_PLAYBACK: Int = 0x03
    const val MODE_MENU: Int = 0x04
    const val MODE_FIRMWARE: Int = 0x05
    const val MODE_VENDOR: Int = 0x09

    // General Mode Commands (0x00)
    const val CMD_GENERAL_SET_MODE = 0x00
    const val CMD_GENERAL_GET_DEVICE_STATUS = 0x01
    const val CMD_GENERAL_GET_PARAMETER_FILE = 0x02
    const val CMD_GENERAL_POWER_OFF = 0x03
    const val CMD_GENERAL_RESTART_STREAMING = 0x04
    const val CMD_GENERAL_AUTH_DEVICE = 0x05
    const val CMD_GENERAL_SET_FLIP = 0x06

    // Record Mode Commands (0x01)
    const val CMD_RECORD_START_STOP = 0x00
    const val CMD_RECORD_AUDIO_TOGGLE = 0x01

    // Capture Mode Commands (0x02)
    const val CMD_CAPTURE_PICTURE = 0x00

    // Playback Mode Commands (0x03)
    const val CMD_PLAYBACK_START = 0x00
    const val CMD_PLAYBACK_PAUSE = 0x01
    const val CMD_PLAYBACK_GET_FILE_COUNT = 0x02
    const val CMD_PLAYBACK_GET_FILE_LIST = 0x03
    const val CMD_PLAYBACK_GET_THUMBNAIL = 0x04
    const val CMD_PLAYBACK_GET_RAW_DATA = 0x05
    const val CMD_PLAYBACK_STOP = 0x06
    const val CMD_PLAYBACK_DELETE_FILE = 0x08

    // Menu Mode Commands (0x04)
    const val CMD_MENU_GET_PARAMETER = 0x00
    const val CMD_MENU_SET_PARAMETER = 0x01
    const val CMD_MENU_SYNC_TIME = 0x02
    const val CMD_MENU_FORMAT_SD = 0x03

    data class Packet(
        val type: Int,
        val mode: Int,
        val cmdId: Int,
        val payload: ByteArray = ByteArray(0)
    ) {
        val isAck: Boolean get() = type == TYPE_ACK
        val isNak: Boolean get() = type == TYPE_NAK

        fun toHexString(maxBytes: Int = 48): String = encodePacket(this).toHex(maxBytes)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Packet) return false
            return type == other.type && mode == other.mode && cmdId == other.cmdId && payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = type
            result = 31 * result + mode
            result = 31 * result + cmdId
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    fun encodePacket(packet: Packet): ByteArray {
        val payloadLen = packet.payload.size
        val out = ByteBuffer.allocate(HEADER_SIZE_FULL + payloadLen).order(ByteOrder.LITTLE_ENDIAN)
        out.put(MAGIC)
        out.putShort(packet.type.toShort())
        out.put(packet.mode.toByte())
        out.put(packet.cmdId.toByte())
        out.putShort(payloadLen.toShort())
        if (payloadLen > 0) {
            out.put(packet.payload)
        }
        return out.array()
    }

    fun buildCommand(mode: Int, cmdId: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        encodePacket(Packet(type = TYPE_CMD, mode = mode, cmdId = cmdId, payload = payload))

    fun buildSetMode(targetMode: Int): ByteArray =
        buildCommand(MODE_GENERAL, CMD_GENERAL_SET_MODE, byteArrayOf(targetMode.toByte()))

    fun buildGetStatus(): ByteArray =
        buildCommand(MODE_GENERAL, CMD_GENERAL_GET_DEVICE_STATUS)

    fun buildGetParameterFile(): ByteArray =
        buildCommand(MODE_GENERAL, CMD_GENERAL_GET_PARAMETER_FILE)

    fun buildRestartStreaming(): ByteArray =
        buildCommand(MODE_GENERAL, CMD_GENERAL_RESTART_STREAMING)

    fun buildPowerOff(): ByteArray =
        buildCommand(MODE_GENERAL, CMD_GENERAL_POWER_OFF)

    fun buildToggleRecord(): ByteArray =
        buildCommand(MODE_RECORD, CMD_RECORD_START_STOP)

    fun buildToggleAudio(enabled: Boolean): ByteArray =
        buildCommand(MODE_RECORD, CMD_RECORD_AUDIO_TOGGLE, byteArrayOf(if (enabled) 1 else 0))

    fun buildCapturePhoto(): ByteArray =
        buildCommand(MODE_CAPTURE, CMD_CAPTURE_PICTURE)

    fun buildGetFileCount(): ByteArray =
        buildCommand(MODE_PLAYBACK, CMD_PLAYBACK_GET_FILE_COUNT)

    fun buildGetFileList(startIndex: Int = 0, count: Int = 50): ByteArray {
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(startIndex.toShort())
        buf.putShort(count.toShort())
        return buildCommand(MODE_PLAYBACK, CMD_PLAYBACK_GET_FILE_LIST, buf.array())
    }

    fun buildDeleteFile(fileIndex: Int): ByteArray {
        val buf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(fileIndex.toShort())
        return buildCommand(MODE_PLAYBACK, CMD_PLAYBACK_DELETE_FILE, buf.array())
    }

    fun buildSetMenuParam(menuId: Int, valueIndex: Int): ByteArray {
        val buf = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(menuId)
        buf.put(1.toByte())
        buf.put(valueIndex.toByte())
        return buildCommand(MODE_MENU, CMD_MENU_SET_PARAMETER, buf.array())
    }

    fun buildSyncTime(calendar: Calendar = Calendar.getInstance()): ByteArray {
        val buf = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(calendar.get(Calendar.YEAR).toShort())
        buf.put((calendar.get(Calendar.MONTH) + 1).toByte())
        buf.put(calendar.get(Calendar.DAY_OF_MONTH).toByte())
        buf.put(calendar.get(Calendar.HOUR_OF_DAY).toByte())
        buf.put(calendar.get(Calendar.MINUTE).toByte())
        buf.put(calendar.get(Calendar.SECOND).toByte())
        return buildCommand(MODE_MENU, CMD_MENU_SYNC_TIME, buf.array())
    }

    fun buildFormatSdCard(): ByteArray =
        buildCommand(MODE_MENU, CMD_MENU_FORMAT_SD, byteArrayOf(0x01))

    /**
     * Parses a raw byte array starting with "GPSOCKET".
     * Returns null if buffer is incomplete or magic does not match.
     */
    fun decodePacket(bytes: ByteArray): Packet? {
        if (bytes.size < HEADER_SIZE_FULL) return null
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return null
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(8)
        val type = buf.short.toInt() and 0xFFFF
        val mode = buf.get().toInt() and 0xFF
        val cmdId = buf.get().toInt() and 0xFF
        val payloadLen = buf.short.toInt() and 0xFFFF
        if (bytes.size < HEADER_SIZE_FULL + payloadLen) return null
        val payload = ByteArray(payloadLen)
        if (payloadLen > 0) {
            buf.get(payload)
        }
        return Packet(type = type, mode = mode, cmdId = cmdId, payload = payload)
    }

    /**
     * Reads one complete GPSOCKET packet from an InputStream.
     * Re-synchronizes by scanning for the "GPSOCKET" magic header if stray bytes appear.
     */
    fun readPacket(input: InputStream, maxPayloadBytes: Int = 512 * 1024): Packet? {
        var matched = 0
        while (matched < MAGIC.size) {
            val b = input.read()
            if (b == -1) return null
            if (b.toByte() == MAGIC[matched]) {
                matched++
            } else {
                matched = if (b.toByte() == MAGIC[0]) 1 else 0
            }
        }

        val restHeader = readExact(input, 6) ?: return null
        val headerBuf = ByteBuffer.wrap(restHeader).order(ByteOrder.LITTLE_ENDIAN)
        val type = headerBuf.short.toInt() and 0xFFFF
        val mode = headerBuf.get().toInt() and 0xFF
        val cmdId = headerBuf.get().toInt() and 0xFF
        val payloadLen = headerBuf.short.toInt() and 0xFFFF

        if (payloadLen > maxPayloadBytes) return null
        // NAK: dua byte ini adalah kode galat, bukan panjang data
        if (type == TYPE_NAK) return Packet(type, mode, cmdId)
        val payload = if (payloadLen > 0) readExact(input, payloadLen) ?: return null else ByteArray(0)
        return Packet(type = type, mode = mode, cmdId = cmdId, payload = payload)
    }

    private fun readExact(input: InputStream, length: Int): ByteArray? {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read == -1) return null
            offset += read
        }
        return out
    }

    /**
     * Parses a device status payload returned by CMD_GENERAL_GET_DEVICE_STATUS.
     * Handles variable firmware payload lengths gracefully.
     */
    fun parseDeviceStatus(payload: ByteArray, current: CameraStatus): CameraStatus {
        if (payload.isEmpty()) return current
        val modeByte = payload[0].toInt() and 0xFF
        val cameraMode = if (modeByte == MODE_CAPTURE) CameraMode.PHOTO else CameraMode.VIDEO
        val isRec = if (payload.size >= 2) (payload[1].toInt() and 0x01) != 0 else current.isRecording
        val batteryRaw = if (payload.size >= 3) payload[2].toInt() and 0xFF else null
        val batteryPct = batteryRaw?.let {
            when {
                it in 0..4 -> (it * 25).coerceIn(0, 100)
                it in 5..100 -> it
                else -> current.batteryPercent
            }
        }
        val sdMounted = if (payload.size >= 4) (payload[3].toInt() and 0x01) != 0 else current.sdCardMounted
        val audio = if (payload.size >= 5) (payload[4].toInt() and 0x01) != 0 else current.audioEnabled
        val isCharging = if (payload.size >= 3) (batteryRaw == 0xFF || batteryRaw == 0x05) else current.isCharging

        return current.copy(
            mode = cameraMode,
            isRecording = isRec,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            sdCardMounted = sdMounted,
            audioEnabled = audio
        )
    }

    /** Status GoPlus: [mode][bit0 rekam, bit1 audio][streaming][baterai 0..4][adaptor] */
    fun parseGoPlusStatus(p: ByteArray, current: CameraStatus): CameraStatus {
        if (p.size < 4) return current
        fun u(i: Int) = p[i].toInt() and 0xFF
        val mode = u(0)
        val level = u(2) and 0x7F
        val at = if (mode == 1) 10 else 5
        val remain = if (p.size >= at + 4) (0..3).fold(0L) { a, i -> a or (u(at + i).toLong() shl (8 * i)) } else null
        return current.copy(
            mode = if (mode == 1) CameraMode.PHOTO else CameraMode.VIDEO,
            isRecording = mode == 0 && u(1) and 1 != 0,
            audioEnabled = u(1) and 2 != 0,
            batteryPercent = if (level <= 4) level * 25 else null,
            isCharging = level == 5 || u(3) and 1 != 0,
            remainSeconds = if (mode == 0) remain else current.remainSeconds
        )
    }

    /** Daftar nama GoPlus: [jumlah] lalu record 13 byte (tipe, indeks, waktu, ukuran KB). */
    fun parseNameList(p: ByteArray): List<CameraMediaItem> {
        if (p.isEmpty()) return emptyList()
        fun u(i: Int) = p[i].toInt() and 0xFF
        val size = if (u(0) > 0) maxOf(13, (p.size - 1) / u(0)) else 13
        return (0 until u(0)).map { 1 + it * size }.filter { it + 13 <= p.size }.map { o ->
            val photo = p[o].toInt().toChar().uppercaseChar() == 'J'
            val index = u(o + 1) or (u(o + 2) shl 8)
            val kb = (0..3).fold(0L) { a, i -> a or (u(o + 9 + i).toLong() shl (8 * i)) }
            val name = if (photo) "PICT%04d.jpg".format(index) else "MOVI%04d.avi".format(index)
            CameraMediaItem(
                id = "${index}_$name", name = name, path = name, isVideo = !photo,
                sizeBytes = kb * 1024, downloadUrl = "gp:$index", index = index,
                timestampText = "20%02d-%02d-%02d %02d:%02d".format(u(o + 3), u(o + 4), u(o + 5), u(o + 6), u(o + 7))
            )
        }
    }

    /**
     * Parses GPCV4247 Playback file list payload (variable ASCII/null-terminated filename records).
     */
    fun parseFileList(payload: ByteArray, hostIp: String, streamPort: Int): List<CameraMediaItem> {
        if (payload.isEmpty()) return emptyList()
        val text = String(payload, StandardCharsets.US_ASCII)
        val regex = Regex("""([A-Za-z0-9_/\-]+\.(?:AVI|MOV|MP4|JPG|JPEG))""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).map { it.groupValues[1] }.distinct().toList()
        return matches.mapIndexed { idx, rawName ->
            val cleanName = rawName.substringAfterLast('/')
            val lower = cleanName.lowercase(Locale.ROOT)
            val isVideo = lower.endsWith(".avi") || lower.endsWith(".mov") || lower.endsWith(".mp4")
            CameraMediaItem(
                id = "${idx}_$cleanName",
                name = cleanName,
                path = rawName,
                isVideo = isVideo,
                downloadUrl = "http://$hostIp:$streamPort/$rawName",
                thumbnailUrl = if (!isVideo) "http://$hostIp:$streamPort/$rawName" else null
            )
        }
    }

    /**
     * Parses an XML parameter list returned by CMD_GENERAL_GET_PARAMETER_FILE.
     */
    fun parseMenuXml(xmlText: String): List<MenuOption> {
        val result = mutableListOf<MenuOption>()
        val itemRegex = Regex("""<Item[^>]*>.*?</Item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val idRegex = Regex("""<ID>(.*?)</ID>""", RegexOption.IGNORE_CASE)
        val nameRegex = Regex("""<Name>(.*?)</Name>""", RegexOption.IGNORE_CASE)
        val valueRegex = Regex("""<Default>(.*?)</Default>""", RegexOption.IGNORE_CASE)
        val optionRegex = Regex("""<Option[^>]*id=["']?([^"'>]+)["']?[^>]*>(.*?)</Option>""", RegexOption.IGNORE_CASE)

        for (match in itemRegex.findAll(xmlText)) {
            val block = match.value
            val id = idRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val name = nameRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val cur = valueRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val opts = optionRegex.findAll(block).map { it.groupValues[1].trim() to it.groupValues[2].trim() }.toList()
            if (id.isNotEmpty() && name.isNotEmpty()) {
                result.add(MenuOption(id = id, name = name, currentValue = cur, options = opts))
            }
        }
        // Format XML GoPlus: <Setting><Name/><ID/>...<Value><Name/><ID/></Value></Setting>
        val flags = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        fun tag(x: String, t: String) = Regex("<$t>(.*?)</$t>", flags).find(x)?.groupValues?.get(1)?.trim().orEmpty()
        for (m in Regex("<Setting>(.*?)</Setting>", flags).findAll(xmlText)) {
            val x = m.groupValues[1]
            val head = x.substringBefore("<Values>")
            val opts = Regex("<Value>(.*?)</Value>", flags).findAll(x).map { tag(it.value, "ID") to tag(it.value, "Name") }.toList()
            result.add(MenuOption(id = tag(head, "ID"), name = tag(head, "Name"), currentValue = tag(x, "Default"), options = opts))
        }
        return result
    }

    /**
     * Builds a simple raw JPEG output stream helper when collecting chunked socket payloads.
     */
    fun concatPayloads(packets: List<Packet>): ByteArray {
        val out = ByteArrayOutputStream()
        packets.forEach { out.write(it.payload) }
        return out.toByteArray()
    }
}

fun ByteArray.toHex(maxBytes: Int = 48): String {
    val limit = minOf(size, maxBytes)
    val sb = StringBuilder(limit * 3)
    for (i in 0 until limit) {
        if (i > 0) sb.append(' ')
        sb.append(String.format(Locale.US, "%02X", this[i].toInt() and 0xFF))
    }
    if (size > maxBytes) sb.append(" ...")
    return sb.toString()
}
