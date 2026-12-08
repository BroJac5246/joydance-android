package com.brojac5246.joydance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class JoyConReportParserTest {
    @Test
    fun decodesFirstMotionSampleFromFullReport() {
        val report = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(12, 4096)
            .putShort(14, -2048)
            .putShort(16, 1024)
            .putShort(18, 1000)
            .putShort(20, -500)
            .putShort(22, 250)
            .array()

        val motion = JoyConReportParser.motionSample(0x30, report)!!

        assertEquals(0.999424, motion.accelerationX, 0.000001)
        assertEquals(-0.499712, motion.accelerationY, 0.000001)
        assertEquals(0.249856, motion.accelerationZ, 0.000001)
        assertEquals(61.03, motion.gyroX, 0.000001)
        assertEquals(-30.515, motion.gyroY, 0.000001)
        assertEquals(15.2575, motion.gyroZ, 0.000001)
    }

    @Test
    fun ignoresOtherReportsAndShortPayloads() {
        assertNull(JoyConReportParser.motionSample(0x21, ByteArray(48)))
        assertNull(JoyConReportParser.motionSample(0x30, ByteArray(47)))
    }
}
