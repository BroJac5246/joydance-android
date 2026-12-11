package com.brojac5246.joydance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class JoyConReportParserTest {
    @Test
    fun decodesAllMotionSamplesFromFullReport() {
        val report = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(12, 4096)
            .putShort(14, -2048)
            .putShort(16, 1024)
            .putShort(18, 1000)
            .putShort(20, -500)
            .putShort(22, 250)
            .putShort(24, 2048)
            .putShort(26, 1024)
            .putShort(28, -512)
            .putShort(36, -1024)
            .putShort(38, 512)
            .putShort(40, 256)
            .array()

        val motions = JoyConReportParser.motionSamples(0x30, report, isLeft = true)

        assertEquals(3, motions.size)
        assertEquals(0.999424, motions[0].accelerationX, 0.000001)
        assertEquals(-0.499712, motions[0].accelerationY, 0.000001)
        assertEquals(0.249856, motions[0].accelerationZ, 0.000001)
        assertEquals(61.03, motions[0].gyroX, 0.000001)
        assertEquals(-30.515, motions[0].gyroY, 0.000001)
        assertEquals(15.2575, motions[0].gyroZ, 0.000001)
        assertEquals(0.499712, motions[1].accelerationX, 0.000001)
        assertEquals(-0.249856, motions[1].accelerationY, 0.000001)
        assertEquals(0.124928, motions[1].accelerationZ, 0.000001)
        assertEquals(-0.249856, motions[2].accelerationX, 0.000001)
        assertEquals(0.124928, motions[2].accelerationY, 0.000001)
        assertEquals(0.062464, motions[2].accelerationZ, 0.000001)
    }

    @Test
    fun rightJoyConUsesReferenceCoordinateConvention() {
        val report = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(12, 4096)
            .putShort(14, 2048)
            .putShort(16, -1024)
            .array()

        val motion = JoyConReportParser.motionSamples(0x30, report, isLeft = false).first()

        assertEquals(0.999424, motion.accelerationX, 0.000001)
        assertEquals(-0.499712, motion.accelerationY, 0.000001)
        assertEquals(0.249856, motion.accelerationZ, 0.000001)
    }

    @Test
    fun ignoresOtherReportsAndShortPayloads() {
        assertTrue(JoyConReportParser.motionSamples(0x21, ByteArray(48), isLeft = true).isEmpty())
        assertTrue(JoyConReportParser.motionSamples(0x30, ByteArray(47), isLeft = true).isEmpty())
        assertNull(JoyConReportParser.motionSample(0x30, ByteArray(47)))
    }
}
