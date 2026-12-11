package com.brojac5246.joydance

import android.content.Context
import android.hardware.hid.HidDevice
import android.hardware.hid.HidDeviceListener
import android.hardware.hid.HidEventListener
import android.hardware.hid.HidManager
import android.hardware.hid.Report
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

@RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
class AndroidHidAccess(
    context: Context,
    private val onStateChanged: (String, List<HidControllerSnapshot>) -> Unit,
    private val onMotionSamples: (String, List<JoyConAcceleration>) -> Unit,
) {
    private val manager = context.getSystemService(HidManager::class.java)
    private val executor: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor()
    private val devices = linkedMapOf<String, HidDevice>()
    private val eventListeners = linkedMapOf<String, HidEventListener>()
    private val snapshots = linkedMapOf<String, HidControllerSnapshot>()
    private val lastUiUpdate = mutableMapOf<String, Long>()
    private val packetNumbers = mutableMapOf<String, Int>()
    private var isStarted = false

    private val deviceListener = object : HidDeviceListener {
        override fun onHidDeviceAdded(device: HidDevice) {
            addDevice(device)
        }

        override fun onHidDeviceRemoved(device: HidDevice) {
            removeDevice(device.uniqueId)
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        executor.execute {
            val hidManager = manager
            if (hidManager == null) {
                onStateChanged(
                    "This Android device does not provide the raw HID service.",
                    emptyList(),
                )
                return@execute
            }

            try {
                if (!hidManager.canEnumerateDevices()) {
                    onStateChanged(
                        "Android has not granted JoyDance access to HID devices. " +
                            "Enable HID access for JoyDance in Settings > Special app access, then scan again.",
                        emptyList(),
                    )
                    return@execute
                }

                hidManager.registerListener(deviceListener, executor)
                hidManager.devices.forEach(::addDevice)
                publishStatus()
            } catch (error: SecurityException) {
                onStateChanged(
                    "Android denied HID access: ${error.message ?: "permission required"}",
                    emptyList(),
                )
            }
        }
    }

    fun close() {
        if (!isStarted) {
            executor.shutdownNow()
            return
        }

        manager?.unregisterListener(deviceListener)
        executor.execute {
            devices.forEach { (id, device) ->
                eventListeners.remove(id)?.let { device.unregisterEventListener(it) }
                device.close()
            }
            devices.clear()
            snapshots.clear()
            lastUiUpdate.clear()
            packetNumbers.clear()
        }
        isStarted = false
        executor.shutdown()
    }

    private fun addDevice(device: HidDevice) {
        if (
            device.vendorId != JOYCON_VENDOR_ID ||
            device.productId !in JOYCON_PRODUCT_IDS
        ) {
            return
        }

        val id = device.uniqueId
        if (id in devices) return

        devices[id] = device
        snapshots[id] = HidControllerSnapshot(
            uniqueId = id,
            name = device.name,
            productId = device.productId,
        )
        publishStatus()

        try {
            device.open(executor, object : OutcomeReceiver<HidDevice, Exception> {
                override fun onResult(openedDevice: HidDevice) {
                    try {
                        val listener = createEventListener(id)
                        eventListeners[id] = listener
                        openedDevice.registerEventListener(executor, listener)
                        updateSnapshot(id) {
                            it.copy(lastReport = "Connected; waiting for raw reports")
                        }
                        enableMotionReports(id, openedDevice)
                    } catch (error: SecurityException) {
                        updateSnapshot(id) {
                            it.copy(lastReport = "HID permission was revoked: ${error.message}")
                        }
                    }
                }

                override fun onError(error: Exception) {
                    updateSnapshot(id) {
                        it.copy(lastReport = "Could not open HID device: ${error.message}")
                    }
                }
            })
        } catch (error: SecurityException) {
            updateSnapshot(id) {
                it.copy(lastReport = "HID permission is required: ${error.message}")
            }
        }
    }

    private fun createEventListener(id: String) = object : HidEventListener {
        override fun onInputReport(report: Report) {
            val dataBuffer = report.data.duplicate()
            val data = ByteArray(dataBuffer.remaining())
            dataBuffer.get(data)
            val isLeft = deviceProductIsLeft(id)
            val motions = JoyConReportParser.motionSamples(report.reportId, data, isLeft)
            val preview = JoyConReportParser.reportPreview(report.reportId, data, isLeft)
            if (motions.isNotEmpty()) {
                onMotionSamples(id, motions.map { it.scoringAcceleration })
            }
            val now = System.nanoTime()

            val snapshot = snapshots[id] ?: return
            val updated = snapshot.copy(
                reportCount = snapshot.reportCount + 1,
                lastReport = preview,
            )
            snapshots[id] = updated

            val previousUpdate = lastUiUpdate[id] ?: 0L
            if (now - previousUpdate >= 100_000_000L) {
                lastUiUpdate[id] = now
                publishStatus()
            }
        }

        override fun onError(cause: Exception) {
            updateSnapshot(id) { it.copy(lastReport = "HID report error: ${cause.message}") }
        }

        override fun onDisconnected() {
            removeDevice(id)
        }
    }

    private fun enableMotionReports(id: String, device: HidDevice) {
        sendSubcommand(id, device, 0x40, 0x01) { error ->
            if (error != null) {
                updateSnapshot(id) { it.copy(lastReport = "Could not enable IMU: ${error.message}") }
                return@sendSubcommand
            }

            executor.schedule({
                sendSubcommand(id, device, 0x03, 0x30) { modeError ->
                    if (modeError != null) {
                        updateSnapshot(id) {
                            it.copy(lastReport = "Could not enable motion reports: ${modeError.message}")
                        }
                    }
                }
            }, 20, TimeUnit.MILLISECONDS)
        }
    }

    private fun sendSubcommand(
        id: String,
        device: HidDevice,
        command: Int,
        argument: Int,
        onComplete: (Exception?) -> Unit,
    ) {
        val payload = ByteArray(11)
        payload[0] = (packetNumbers[id] ?: 0).toByte()
        packetNumbers[id] = ((packetNumbers[id] ?: 0) + 1) and 0x0F
        payload[9] = command.toByte()
        payload[10] = argument.toByte()

        try {
            device.sendOutputReport(
                Report(0x01, ByteBuffer.wrap(payload)),
                executor,
                object : OutcomeReceiver<Void, Exception> {
                    override fun onResult(result: Void?) = onComplete(null)

                    override fun onError(error: Exception) = onComplete(error)
                },
            )
        } catch (error: SecurityException) {
            onComplete(error)
        }
    }

    private fun updateSnapshot(
        id: String,
        transform: (HidControllerSnapshot) -> HidControllerSnapshot,
    ) {
        val snapshot = snapshots[id] ?: return
        snapshots[id] = transform(snapshot)
        publishStatus()
    }

    private fun removeDevice(id: String) {
        val device = devices.remove(id)
        eventListeners.remove(id)?.let { device?.unregisterEventListener(it) }
        device?.close()
        snapshots.remove(id)
        lastUiUpdate.remove(id)
        packetNumbers.remove(id)
        publishStatus()
    }

    private fun publishStatus() {
        val connected = snapshots.values.toList()
        val status = when {
            connected.isEmpty() -> "No paired original Joy-Cons are available through raw HID."
            else -> "Raw HID connected to ${connected.size} Joy-Con(s); reports stay separate per controller."
        }
        onStateChanged(status, connected)
    }

    private fun deviceProductIsLeft(id: String): Boolean =
        devices[id]?.productId == JOYCON_LEFT_PRODUCT_ID

    private companion object {
        const val JOYCON_VENDOR_ID = 0x057E
        const val JOYCON_LEFT_PRODUCT_ID = 0x2006
        val JOYCON_PRODUCT_IDS = setOf(JOYCON_LEFT_PRODUCT_ID, 0x2007)
    }
}
