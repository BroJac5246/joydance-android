package com.brojac5246.joydance

import android.hardware.input.InputManager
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

private data class ControllerInfo(
    val id: Int,
    val name: String,
    val sources: String,
    val axes: List<String>,
)

class MainActivity : ComponentActivity(), InputManager.InputDeviceListener {
    private lateinit var inputManager: InputManager
    private var controllers by mutableStateOf<List<ControllerInfo>>(emptyList())
    private var selectedDeviceId by mutableStateOf<Int?>(null)
    private var lastInput by mutableStateOf("No controller input received yet.")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inputManager = getSystemService(INPUT_SERVICE) as InputManager
        refreshControllers()
        inputManager.registerInputDeviceListener(this, null)

        enableEdgeToEdge()
        setContent {
            JoyDanceTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { insets ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(insets)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("JoyDance", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Input test: pair a Joy-Con in Android Bluetooth settings, " +
                                "then select it below. Keep this screen open and press buttons " +
                                "or move the stick.",
                            style = MaterialTheme.typography.bodyMedium,
                        )

                        Text("Connected controllers", style = MaterialTheme.typography.titleMedium)
                        if (controllers.isEmpty()) {
                            Text("No game controller detected. Pair the Joy-Con, then return here.")
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(controllers, key = { it.id }) { controller ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedDeviceId = controller.id },
                                    ) {
                                        Column(Modifier.padding(12.dp)) {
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
                                        }
                                    }
                                }
                            }
                        }

                        val selected = controllers.firstOrNull { it.id == selectedDeviceId }
                        Text(
                            "Selected: ${selected?.name ?: "none"}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(lastInput, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "This test reports Android game-controller events (buttons and " +
                                "sticks). It does not yet read the Joy-Con's raw Bluetooth " +
                                "motion-sensor reports.",
                            style = MaterialTheme.typography.bodySmall,
                        )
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
