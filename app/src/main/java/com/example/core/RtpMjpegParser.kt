package com.example.core

import java.io.ByteArrayOutputStream

/**
 * Pure Kotlin low-latency RTP/MJPEG (RFC 2435, Payload Type 26) depacketizer
 * and multipart HTTP JPEG boundary frame extractor.
 *
 * Designed for zero-GOP-latency streaming from Generalplus GPCV4247 cameras.
 */
class RtpMjpegDepacketizer {

    private var currentTimestamp: Long = -1L
    private var frameBuffer = ByteArrayOutputStream(65536)
    private var frameHasHeader = false
    private var currentType = 0
    private var currentQ = 75
    private var currentWidth = 0
    private var currentHeight = 0

    var droppedFrames: Long = 0L
        private set

    /**
     * Feeds a single UDP RTP packet. Returns a complete JPEG frame byte array
     * when the RTP Marker (M) bit arrives, or null if more fragments are needed.
     */
    fun pushRtpPacket(packet: ByteArray, length: Int = packet.size): ByteArray? {
        if (length < 20) return null

        val vpxcc = packet[0].toInt() and 0xFF
        val version = (vpxcc ushr 6) and 0x03
        if (version != 2) return null

        val hasPadding = (vpxcc and 0x20) != 0
        val hasExtension = (vpxcc and 0x10) != 0
        val csrcCount = vpxcc and 0x0F

        val mpt = packet[1].toInt() and 0xFF
        val marker = (mpt and 0x80) != 0
        val payloadType = mpt and 0x7F
        if (payloadType != RTP_PT_JPEG) return null

        val timestamp = ((packet[4].toLong() and 0xFF) shl 24) or
            ((packet[5].toLong() and 0xFF) shl 16) or
            ((packet[6].toLong() and 0xFF) shl 8) or
            (packet[7].toLong() and 0xFF)

        var offset = 12 + (csrcCount * 4)
        if (hasExtension) {
            if (offset + 4 > length) return null
            val extLenWords = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
            offset += 4 + (extLenWords * 4)
        }

        var end = length
        if (hasPadding) {
            val padLen = packet[length - 1].toInt() and 0xFF
            end = (length - padLen).coerceAtLeast(offset)
        }

        // RFC 2435 main JPEG header (8 bytes)
        if (offset + 8 > end) return null
        val fragOffset = ((packet[offset + 1].toInt() and 0xFF) shl 16) or
            ((packet[offset + 2].toInt() and 0xFF) shl 8) or
            (packet[offset + 3].toInt() and 0xFF)
        val type = packet[offset + 4].toInt() and 0xFF
        val q = packet[offset + 5].toInt() and 0xFF
        val width = (packet[offset + 6].toInt() and 0xFF) * 8
        val height = (packet[offset + 7].toInt() and 0xFF) * 8
        offset += 8

        // Restart marker header (types 64..127)
        var dri = 0
        if (type in 64..127) {
            if (offset + 4 > end) return null
            dri = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
            offset += 4
        }

        // Quantization table header (when Q >= 128 on first fragment)
        var lqt: ByteArray? = null
        var cqt: ByteArray? = null
        if (q >= 128 && fragOffset == 0) {
            if (offset + 4 > end) return null
            val qLen = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
            offset += 4
            if (offset + qLen > end) return null
            if (qLen >= 64) {
                lqt = packet.copyOfRange(offset, offset + 64)
                cqt = if (qLen >= 128) packet.copyOfRange(offset + 64, offset + 128) else lqt
            }
            offset += qLen
        }

        // New timestamp arrived before previous frame finished -> drop incomplete frame (low latency!)
        if (currentTimestamp != -1L && timestamp != currentTimestamp) {
            droppedFrames++
            resetFrame()
        }

        if (fragOffset == 0) {
            frameBuffer.reset()
            currentTimestamp = timestamp
            currentType = type and 0x01
            currentQ = q
            currentWidth = width
            currentHeight = height

            // If payload already starts with SOI (FF D8), write raw bytes directly
            val startsWithSoi = (offset + 1 < end) &&
                (packet[offset] == 0xFF.toByte() && packet[offset + 1] == 0xD8.toByte())
            if (!startsWithSoi && width > 0 && height > 0) {
                val hdr = buildJpegHeader(
                    type = currentType,
                    q = currentQ,
                    width = width,
                    height = height,
                    dri = dri,
                    customLqt = lqt,
                    customCqt = cqt
                )
                frameBuffer.write(hdr)
            }
            frameHasHeader = true
        } else if (!frameHasHeader) {
            // Missed the beginning fragment of this frame; drop for low latency
            return null
        }

        if (offset < end) {
            frameBuffer.write(packet, offset, end - offset)
        }

        if (marker && frameHasHeader && frameBuffer.size() > 64) {
            val raw = frameBuffer.toByteArray()
            val needsEoi = !(raw.size >= 2 && raw[raw.size - 2] == 0xFF.toByte() && raw[raw.size - 1] == 0xD9.toByte())
            val finalFrame = if (needsEoi) {
                frameBuffer.write(0xFF)
                frameBuffer.write(0xD9)
                frameBuffer.toByteArray()
            } else {
                raw
            }
            resetFrame()
            return finalFrame
        }
        return null
    }

    fun resetFrame() {
        frameBuffer.reset()
        currentTimestamp = -1L
        frameHasHeader = false
    }

    companion object {
        const val RTP_PT_JPEG = 26

        // Standard ISO/IEC 10918-1 luminance quantization table
        private val BASE_LQT = intArrayOf(
            16, 11, 10, 16, 24, 40, 51, 61,
            12, 12, 14, 19, 26, 58, 60, 55,
            14, 13, 16, 24, 40, 57, 69, 56,
            14, 17, 22, 29, 51, 87, 80, 62,
            18, 22, 37, 56, 68, 109, 103, 77,
            24, 35, 55, 64, 81, 104, 113, 92,
            49, 64, 78, 87, 103, 121, 120, 101,
            72, 92, 95, 98, 112, 100, 103, 99
        )

        // Standard ISO/IEC 10918-1 chrominance quantization table
        private val BASE_CQT = intArrayOf(
            17, 18, 24, 47, 99, 99, 99, 99,
            18, 21, 26, 66, 99, 99, 99, 99,
            24, 26, 56, 99, 99, 99, 99, 99,
            47, 66, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99,
            99, 99, 99, 99, 99, 99, 99, 99
        )

        // Standard Huffman tables (DC/AC Luminance & Chrominance) per RFC 2435 Appendix B
        private val LUM_DC_CODELENS = intArrayOf(0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0)
        private val LUM_DC_SYMBOLS = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        private val CHM_DC_CODELENS = intArrayOf(0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0)
        private val CHM_DC_SYMBOLS = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        private val LUM_AC_CODELENS = intArrayOf(0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d)
        private val LUM_AC_SYMBOLS = intArrayOf(
            0x01, 0x02, 0x03, 0x00, 0x04, 0x11, 0x05, 0x12,
            0x21, 0x31, 0x41, 0x06, 0x13, 0x51, 0x61, 0x07,
            0x22, 0x71, 0x14, 0x32, 0x81, 0x91, 0xa1, 0x08,
            0x23, 0x42, 0xb1, 0xc1, 0x15, 0x52, 0xd1, 0xf0,
            0x24, 0x33, 0x62, 0x72, 0x82, 0x09, 0x0a, 0x16,
            0x17, 0x18, 0x19, 0x1a, 0x25, 0x26, 0x27, 0x28,
            0x29, 0x2a, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39,
            0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49,
            0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59,
            0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69,
            0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79,
            0x7a, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x89,
            0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98,
            0x99, 0x9a, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7,
            0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6,
            0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3, 0xc4, 0xc5,
            0xc6, 0xc7, 0xc8, 0xc9, 0xca, 0xd2, 0xd3, 0xd4,
            0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda, 0xe1, 0xe2,
            0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea,
            0xf1, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8,
            0xf9, 0xfa
        )
        private val CHM_AC_CODELENS = intArrayOf(0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77)
        private val CHM_AC_SYMBOLS = intArrayOf(
            0x00, 0x01, 0x02, 0x03, 0x11, 0x04, 0x05, 0x21,
            0x31, 0x06, 0x12, 0x41, 0x51, 0x07, 0x61, 0x71,
            0x13, 0x22, 0x32, 0x81, 0x08, 0x14, 0x42, 0x91,
            0xa1, 0xb1, 0xc1, 0x09, 0x23, 0x33, 0x52, 0xf0,
            0x15, 0x62, 0x72, 0xd1, 0x0a, 0x16, 0x24, 0x34,
            0xe1, 0x25, 0xf1, 0x17, 0x18, 0x19, 0x1a, 0x26,
            0x27, 0x28, 0x29, 0x2a, 0x35, 0x36, 0x37, 0x38,
            0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48,
            0x49, 0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58,
            0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68,
            0x69, 0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78,
            0x79, 0x7a, 0x82, 0x83, 0x84, 0x85, 0x86, 0x87,
            0x88, 0x89, 0x8a, 0x92, 0x93, 0x94, 0x95, 0x96,
            0x97, 0x98, 0x99, 0x9a, 0xa2, 0xa3, 0xa4, 0xa5,
            0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4,
            0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3,
            0xc4, 0xc5, 0xc6, 0xc7, 0xc8, 0xc9, 0xca, 0xd2,
            0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda,
            0xe2, 0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9,
            0xea, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8,
            0xf9, 0xfa
        )

        fun makeQuantTable(base: IntArray, quality: Int): ByteArray {
            val q = quality.coerceIn(1, 99)
            val factor = if (q < 50) 5000 / q else 200 - q * 2
            val out = ByteArray(64)
            for (i in 0 until 64) {
                var v = (base[i] * factor + 50) / 100
                if (v < 1) v = 1
                if (v > 255) v = 255
                out[i] = v.toByte()
            }
            return out
        }

        fun buildJpegHeader(
            type: Int,
            q: Int,
            width: Int,
            height: Int,
            dri: Int = 0,
            customLqt: ByteArray? = null,
            customCqt: ByteArray? = null
        ): ByteArray {
            val out = ByteArrayOutputStream(640)
            // SOI
            out.write(0xFF); out.write(0xD8)

            // DQT
            val lqt = customLqt ?: makeQuantTable(BASE_LQT, q.coerceIn(1, 99))
            val cqt = customCqt ?: makeQuantTable(BASE_CQT, q.coerceIn(1, 99))
            writeDqt(out, 0, lqt)
            writeDqt(out, 1, cqt)

            // DRI
            if (dri > 0) {
                out.write(0xFF); out.write(0xDD)
                out.write(0x00); out.write(0x04)
                out.write((dri ushr 8) and 0xFF); out.write(dri and 0xFF)
            }

            // SOF0
            out.write(0xFF); out.write(0xC0)
            out.write(0x00); out.write(0x11)
            out.write(8)
            out.write((height ushr 8) and 0xFF); out.write(height and 0xFF)
            out.write((width ushr 8) and 0xFF); out.write(width and 0xFF)
            out.write(3)
            out.write(1); out.write(if (type == 0) 0x21 else 0x22); out.write(0)
            out.write(2); out.write(0x11); out.write(1)
            out.write(3); out.write(0x11); out.write(1)

            // DHT
            writeDht(out, 0x00, LUM_DC_CODELENS, LUM_DC_SYMBOLS)
            writeDht(out, 0x10, LUM_AC_CODELENS, LUM_AC_SYMBOLS)
            writeDht(out, 0x01, CHM_DC_CODELENS, CHM_DC_SYMBOLS)
            writeDht(out, 0x11, CHM_AC_CODELENS, CHM_AC_SYMBOLS)

            // SOS
            out.write(0xFF); out.write(0xDA)
            out.write(0x00); out.write(0x0C)
            out.write(3)
            out.write(1); out.write(0x00)
            out.write(2); out.write(0x11)
            out.write(3); out.write(0x11)
            out.write(0x00); out.write(0x3F); out.write(0x00)

            return out.toByteArray()
        }

        private fun writeDqt(out: ByteArrayOutputStream, tableId: Int, table: ByteArray) {
            out.write(0xFF); out.write(0xDB)
            out.write(0x00); out.write(67)
            out.write(tableId and 0xFF)
            out.write(table)
        }

        private fun writeDht(out: ByteArrayOutputStream, classAndId: Int, codeLens: IntArray, symbols: IntArray) {
            val len = 2 + 1 + 16 + symbols.size
            out.write(0xFF); out.write(0xC4)
            out.write((len ushr 8) and 0xFF); out.write(len and 0xFF)
            out.write(classAndId)
            for (c in codeLens) out.write(c)
            for (s in symbols) out.write(s)
        }
    }
}

/**
 * Extracts raw JPEG frames bounded by SOI (0xFF 0xD8) and EOI (0xFF 0xD9) from an HTTP MJPEG stream.
 */
class MjpegStreamExtractor {
    private val buffer = ByteArrayOutputStream(98304)
    private var inFrame = false
    private var prevByte = -1

    fun feed(chunk: ByteArray, length: Int, onFrame: (ByteArray) -> Unit) {
        for (i in 0 until length) {
            val b = chunk[i].toInt() and 0xFF
            if (!inFrame) {
                if (prevByte == 0xFF && b == 0xD8) {
                    buffer.reset()
                    buffer.write(0xFF)
                    buffer.write(0xD8)
                    inFrame = true
                }
            } else {
                buffer.write(b)
                if (prevByte == 0xFF && b == 0xD9) {
                    if (buffer.size() > 100) {
                        onFrame(buffer.toByteArray())
                    }
                    inFrame = false
                    buffer.reset()
                } else if (buffer.size() > 2 * 1024 * 1024) {
                    // Guard against corrupted unbounded frame
                    inFrame = false
                    buffer.reset()
                }
            }
            prevByte = b
        }
    }
}
