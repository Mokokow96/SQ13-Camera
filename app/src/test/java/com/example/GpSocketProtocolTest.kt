package com.example

import com.example.core.CameraMode
import com.example.core.CameraStatus
import com.example.core.GpSocketCodec
import com.example.core.MjpegStreamExtractor
import com.example.core.RtpMjpegDepacketizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

class GpSocketProtocolTest {

    @Test
    fun encodeAndDecodePacket_roundTripMatches() {
        val raw = GpSocketCodec.buildSetMode(GpSocketCodec.MODE_RECORD)
        val decoded = GpSocketCodec.decodePacket(raw)

        assertNotNull(decoded)
        assertEquals(GpSocketCodec.TYPE_CMD, decoded!!.type)
        assertEquals(GpSocketCodec.MODE_GENERAL, decoded.mode)
        assertEquals(GpSocketCodec.CMD_GENERAL_SET_MODE, decoded.cmdId)
        assertArrayEquals(byteArrayOf(0x01), decoded.payload)
    }

    @Test
    fun readPacket_resyncsAfterGarbageBytes() {
        val garbage = byteArrayOf(0x00, 0x11, 0x22, 'G'.code.toByte(), 'X'.code.toByte())
        val valid = GpSocketCodec.encodePacket(
            GpSocketCodec.Packet(
                type = GpSocketCodec.TYPE_ACK,
                mode = GpSocketCodec.MODE_RECORD,
                cmdId = GpSocketCodec.CMD_RECORD_START_STOP,
                payload = byteArrayOf(0x01, 0x00)
            )
        )
        val packet = GpSocketCodec.readPacket(ByteArrayInputStream(garbage + valid))
        assertNotNull(packet)
        assertTrue(packet!!.isAck)
        assertEquals(GpSocketCodec.MODE_RECORD, packet.mode)
        assertEquals(2, packet.payload.size)
    }

    @Test
    fun parseDeviceStatus_updatesModeBatteryAndRecording() {
        val payload = byteArrayOf(
            GpSocketCodec.MODE_CAPTURE.toByte(),
            0x01, // recording
            0x03, // battery 3/4 -> 75%
            0x01, // SD mounted
            0x00  // audio muted
        )
        val updated = GpSocketCodec.parseDeviceStatus(payload, CameraStatus())
        assertEquals(CameraMode.PHOTO, updated.mode)
        assertTrue(updated.isRecording)
        assertEquals(75, updated.batteryPercent)
        assertEquals(true, updated.sdCardMounted)
        assertEquals(false, updated.audioEnabled)
    }

    @Test
    fun parseFileList_extractsVideosAndPhotos() {
        val raw = "DCIM/MOVI0001.AVI\u0000DCIM/PICT0002.JPG\u0000DCIM/MOVI0003.MP4\u0000"
            .toByteArray(StandardCharsets.US_ASCII)
        val items = GpSocketCodec.parseFileList(raw, "192.168.25.1", 8080)
        assertEquals(3, items.size)
        assertTrue(items[0].isVideo)
        assertEquals("MOVI0001.AVI", items[0].name)
        assertTrue(!items[1].isVideo)
        assertEquals("http://192.168.25.1:8080/DCIM/PICT0002.JPG", items[1].downloadUrl)
    }

    @Test
    fun parseMenuXml_extractsOptions() {
        val xml = """
            <Menu>
              <Item><ID>0</ID><Name>Resolution</Name><Default>0</Default>
                <Option id="0">1080P</Option><Option id="1">720P</Option>
              </Item>
            </Menu>
        """.trimIndent()
        val parsed = GpSocketCodec.parseMenuXml(xml)
        assertEquals(1, parsed.size)
        assertEquals("Resolution", parsed[0].name)
        assertEquals(2, parsed[0].options.size)
    }

    @Test
    fun rtpMjpegDepacketizer_reconstructsFrameWithSoiAndEoi() {
        val depack = RtpMjpegDepacketizer()
        val rtpHeader = byteArrayOf(
            0x80.toByte(), // V=2
            (0x80 or 26).toByte(), // M=1, PT=26 (JPEG)
            0x00, 0x01, // seq
            0x00, 0x00, 0x10, 0x00, // timestamp
            0x12, 0x34, 0x56, 0x78 // SSRC
        )
        val jpegRtpHdr = byteArrayOf(
            0x00, 0x00, 0x00, 0x00, // type-specific + frag offset 0
            0x00, // type 4:2:2
            75,   // Q=75
            80,   // width 640 (80*8)
            60    // height 480 (60*8)
        )
        val entropy = ByteArray(128) { 0x42 }
        val frame = depack.pushRtpPacket(rtpHeader + jpegRtpHdr + entropy)
        assertNotNull(frame)
        assertEquals(0xFF.toByte(), frame!![0])
        assertEquals(0xD8.toByte(), frame[1])
        assertEquals(0xFF.toByte(), frame[frame.size - 2])
        assertEquals(0xD9.toByte(), frame[frame.size - 1])
    }

    @Test
    fun mjpegStreamExtractor_splitsMultipartJpegFrames() {
        val extractor = MjpegStreamExtractor()
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
            ByteArray(120) { 0x11 } +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        val boundary = "--frame\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray()
        val combined = boundary + fakeJpeg + boundary + fakeJpeg
        val frames = mutableListOf<ByteArray>()
        extractor.feed(combined, combined.size) { frames.add(it) }
        assertEquals(2, frames.size)
        assertArrayEquals(fakeJpeg, frames[0])
    }
}
