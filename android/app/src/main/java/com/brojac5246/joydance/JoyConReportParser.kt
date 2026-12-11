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
) {
    val scoringAcceleration get() = JoyConAcceleration(
        x = accelerationX,
        y = accelerationY,
        z = accelerationZ,
    )
}

data class JoyConAcceleration(
    val x: Double,
    val y: Double,
    val z: Double,
)

object JoyConReportParser {
    fun motionSamples(
        reportId: Int,
        reportData: ByteArray,
        isLeft: Boolean,
    ): List<JoyConMotionSample> {
        if (reportId != 0x30 || reportData.size < 48) return emptyList()

        val data = ByteBuffer.wrap(reportData).order(ByteOrder.LITTLE_ENDIAN)
        return (0..2).map { sample ->
            val offset = FIRST_SAMPLE_OFFSET + sample * SAMPLE_SIZE
            JoyConMotionSample(
                accelerationX = data.getShort(offset).toDouble() * ACCELERATION_SCALE,
                accelerationY = data.getShort(offset + 2).toDouble() *
                    ACCELERATION_SCALE * if (isLeft) 1 else -1,
                accelerationZ = data.getShort(offset + 4).toDouble() *
                    ACCELERATION_SCALE * if (isLeft) 1 else -1,
                gyroX = data.getShort(offset + 6).toDouble() * GYRO_SCALE,
                gyroY = data.getShort(offset + 8).toDouble() * GYRO_SCALE,
                gyroZ = data.getShort(offset + 10).toDouble() * GYRO_SCALE,
            )
        }
    }

    fun motionSample(
        reportId: Int,
        reportData: ByteArray,
        isLeft: Boolean = true,
    ): JoyConMotionSample? =
        motionSamples(reportId, reportData, isLeft).firstOrNull()

    fun reportPreview(reportId: Int, reportData: ByteArray, isLeft: Boolean = true): String {
        val prefix = reportData.take(10).joinToString(" ") { "%02X".format(it) }
        val motion = motionSample(reportId, reportData, isLeft)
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

    private const val FIRST_SAMPLE_OFFSET = 12
    private const val SAMPLE_SIZE = 12
    private const val ACCELERATION_SCALE = 0.000244
    private const val GYRO_SCALE = 0.06103
}
