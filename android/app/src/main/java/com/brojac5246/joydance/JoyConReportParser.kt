package com.brojac5246.joydance

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class JoyConMotionSample(
    val accelerationX: Double,
    val accelerationY: Double,
    val accelerationZ: Double,
    val gyroX: Double,
    val gyroY: Double,
    val gyroZ: Double,
)

object JoyConReportParser {
    fun motionSample(reportId: Int, reportData: ByteArray): JoyConMotionSample? {
        if (reportId != 0x30 || reportData.size < 48) return null

        val data = ByteBuffer.wrap(reportData).order(ByteOrder.LITTLE_ENDIAN)
        return JoyConMotionSample(
            accelerationX = data.getShort(12).toDouble() * 0.000244,
            accelerationY = data.getShort(14).toDouble() * 0.000244,
            accelerationZ = data.getShort(16).toDouble() * 0.000244,
            gyroX = data.getShort(18).toDouble() * 0.06103,
            gyroY = data.getShort(20).toDouble() * 0.06103,
            gyroZ = data.getShort(22).toDouble() * 0.06103,
        )
    }

    fun reportPreview(reportId: Int, reportData: ByteArray): String {
        val prefix = reportData.take(10).joinToString(" ") { "%02X".format(it) }
        val motion = motionSample(reportId, reportData)
        return if (motion == null) {
            "Report 0x%02X (%d bytes): %s".format(reportId, reportData.size, prefix)
        } else {
            "Report 0x30 (%d bytes) · accel %.2f, %.2f, %.2f g · gyro %.1f, %.1f, %.1f °/s"
                .format(
                    reportData.size,
                    motion.accelerationX,
                    motion.accelerationY,
                    motion.accelerationZ,
                    motion.gyroX,
                    motion.gyroY,
                    motion.gyroZ,
                )
        }
    }
}
