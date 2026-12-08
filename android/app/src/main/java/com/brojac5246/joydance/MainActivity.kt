package com.brojac5246.joydance

import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.brojac5246.joydance.ui.theme.JoyDanceTheme
import java.util.Locale

private const val ACCESS_HID_PERMISSION = "android.permission.ACCESS_HID"
private const val ACCESS_HID_REQUEST_CODE = 2401
private const val ANDROID_HID_API = 37
private const val ANDROID_HID_API_37_2 = 37 * 100_000 + 2

private data class ControllerInfo(
    val id: Int,
    val name: String,
    val sources: String,
    val axes: List<String>,
)

data class HidControllerSnapshot(
    val uniqueId: String,
    val name: String,
    val productId: Int,
    val reportCount: Long = 0,
    val lastReport: String = "Waiting for input reports",
)

class MainActivity : ComponentActivity(), InputManager.InputDeviceListener {
    private lateinit var inputManager: InputManager
    private var controllers by mutableStateOf<List<ControllerInfo>>(emptyList())
    private var selectedDeviceId by mutableStateOf<Int?>(null)
    private var lastInput by mutableStateOf("No controller input received yet.")
    private var hidStatus by mutableStateOf("Raw HID motion input requires Android 17.")
    private var hidControllers by mutableStateOf<List<HidControllerSnapshot>>(emptyList())
    private var hidAccess: AndroidHidAccess? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inputManager = getSystemService(INPUT_SERVICE) as InputManager
        refreshControllers()
        inputManager.registerInputDeviceListener(this, null)

        enableEdgeToEdge()
        setContent {
            JoyDanceTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { insets ->
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(insets)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("JoyDance", style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    "Pair original Joy-Cons in Android Bluetooth settings. " +
                                        "This prototype tests buttons, sticks, and raw motion reports " +
                                        "from multiple controllers.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "Android controller input",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (controllers.isEmpty()) {
                                    Text("No game controller detected.")
                                }
                            }
                        }
                        items(controllers, key = { "input-${it.id}" }) { controller ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedDeviceId = controller.id },
                            ) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        controller.name,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        "ID ${controller.id} · ${controller.sources}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        "Axes: ${controller.axes.ifEmpty { listOf("none reported") }.joinToString()}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (controller.id == selectedDeviceId) {
                                        Text(lastInput, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Raw Joy-Con HID motion",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(hidStatus, style = MaterialTheme.typography.bodyMedium)
                                Button(onClick = ::requestHidAccess) {
                                    Text("Grant HID access and scan")
                                }
                                Text(
                                    "The Android system may ask you to allow JoyDance to access " +
                                        "connected HID devices. Each Joy-Con stays separate.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        items(hidControllers, key = { "hid-${it.uniqueId}" }) { device ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(device.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Product 0x%04X · %s reports".format(
                                            device.productId,
                                            device.reportCount,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        device.lastReport,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshControllers()
    }

    override fun onDestroy() {
        inputManager.unregisterInputDeviceListener(this)
        hidAccess?.close()
        super.onDestroy()
    }

    override fun onInputDeviceAdded(deviceId: Int) = refreshControllers()

    override fun onInputDeviceRemoved(deviceId: Int) = refreshControllers()

    override fun onInputDeviceChanged(deviceId: Int) = refreshControllers()

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.deviceId == selectedDeviceId) {
            lastInput = "${event.device.name}: ${KeyEvent.keyCodeToString(keyCode)} pressed"
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (event.deviceId == selectedDeviceId) {
            lastInput = "${event.device.name}: ${KeyEvent.keyCodeToString(keyCode)} released"
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (
            event.deviceId == selectedDeviceId &&
            event.action == MotionEvent.ACTION_MOVE &&
            event.isFromSource(InputDevice.SOURCE_JOYSTICK)
        ) {
            val axes = event.device.motionRanges
                .filter { it.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }
                .joinToString { range ->
                    "${MotionEvent.axisToString(range.axis)}=" +
                        String.format(Locale.US, "%.2f", event.getAxisValue(range.axis))
                }
            lastInput = "${event.device.name}: $axes"
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == ACCESS_HID_REQUEST_CODE) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startHidAccess()
            } else {
                hidStatus = "HID access was not granted. Buttons and sticks remain available."
            }
        }
    }

    private fun requestHidAccess() {
        if (Build.VERSION.SDK_INT < ANDROID_HID_API) {
            hidStatus = "Raw HID reports require Android 17 (API 37) or newer."
            return
        }

        if (checkSelfPermission(ACCESS_HID_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            startHidAccess()
        } else {
            @Suppress("DEPRECATION")
            requestPermissions(arrayOf(ACCESS_HID_PERMISSION), ACCESS_HID_REQUEST_CODE)
        }
    }

    private fun startHidAccess() {
        if (
            Build.VERSION.SDK_INT < ANDROID_HID_API ||
            Build.VERSION.SDK_INT_FULL < ANDROID_HID_API_37_2
        ) {
            hidStatus =
                "This prototype needs Android 17 Extension 2 or newer for live HID report events."
            return
        }

        hidAccess?.close()
        hidAccess = AndroidHidAccess(this) { status, devices ->
            runOnUiThread {
                hidStatus = status
                hidControllers = devices
            }
        }.also { it.start() }
    }

    private fun refreshControllers() {
        val updated = inputManager.inputDeviceIds
            .map { InputDevice.getDevice(it) }
            .filterNotNull()
            .filter { device ->
                !device.isVirtual &&
                    (device.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
                        device.supportsSource(InputDevice.SOURCE_JOYSTICK) ||
                        device.supportsSource(InputDevice.SOURCE_DPAD))
            }
            .map { device ->
                val sources = listOf(
                    "gamepad" to InputDevice.SOURCE_GAMEPAD,
                    "joystick" to InputDevice.SOURCE_JOYSTICK,
                    "d-pad" to InputDevice.SOURCE_DPAD,
                ).filter { (_, source) -> device.supportsSource(source) }
                    .joinToString()
                val axes = device.motionRanges
                    .filter { it.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK }
                    .map { MotionEvent.axisToString(it.axis) }
                    .distinct()
                ControllerInfo(device.id, device.name, sources, axes)
            }
            .sortedBy { it.name }

        controllers = updated
        if (selectedDeviceId !in updated.map { it.id }) {
            selectedDeviceId = updated.firstOrNull { it.name.contains("joy-con", ignoreCase = true) }
                ?.id
                ?: updated.firstOrNull()?.id
            lastInput = "No controller input received yet."
        }
    }
}
