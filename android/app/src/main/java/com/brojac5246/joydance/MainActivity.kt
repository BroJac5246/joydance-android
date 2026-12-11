package com.brojac5246.joydance

import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.brojac5246.joydance.ui.theme.JoyDanceTheme
import java.util.Locale

private const val ANDROID_HID_API = 37
private const val ANDROID_HID_API_37_2 = 37 * 100_000 + 2
private const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val CONSOLE_ADDRESS_STATE_KEY = "console_address"

private data class SoftwareCredit(
    val name: String,
    val attribution: String,
)

private val softwareCredits = listOf(
    SoftwareCredit(
        "JoyDance by redphx",
        "MIT License. Copyright (c) 2023 redphx. " +
            "Reference implementation for the Fast-mode Just Dance v2 pairing handshake, " +
            "Joy-Con report setup, and motion decoding. This Android app independently " +
            "implements those components in Kotlin.\nhttps://github.com/redphx/joydance\n\n" +
            "MIT License\n\n" +
            "Permission is hereby granted, free of charge, to any person obtaining a copy " +
            "of this software and associated documentation files (the \"Software\"), to deal " +
            "in the Software without restriction, including without limitation the rights " +
            "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell " +
            "copies of the Software, and to permit persons to whom the Software is " +
            "furnished to do so, subject to the following conditions:\n\n" +
            "The above copyright notice and this permission notice shall be included in all " +
            "copies or substantial portions of the Software.\n\n" +
            "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR " +
            "IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, " +
            "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE " +
            "AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER " +
            "LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, " +
            "OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.",
    ),
    SoftwareCredit(
        "joy-con-webhid by tomayac",
        "Studied as a reference for browser-based Joy-Con HID access and motion reports. " +
            "The demo is not included in this app. Apache License 2.0.\n" +
            "https://github.com/tomayac/joy-con-webhid\n" +
            "https://www.apache.org/licenses/LICENSE-2.0",
    ),
    SoftwareCredit(
        "OkHttp 4.12.0 and Okio 3.6.0",
        "Square's HTTP and WebSocket client; Okio is its transitive I/O dependency. " +
            "Apache License 2.0.\nhttps://square.github.io/okhttp/\n" +
            "https://square.github.io/okio/\nhttps://www.apache.org/licenses/LICENSE-2.0",
    ),
    SoftwareCredit(
        "AndroidX and Jetpack Compose",
        "AndroidX Core KTX, Lifecycle, Activity Compose, Compose UI, and Material 3 " +
            "are used by the app. AndroidX Test and Espresso are used by tests. " +
            "Apache License 2.0.\nhttps://developer.android.com/jetpack/androidx\n" +
            "https://developer.android.com/jetpack/compose\n" +
            "https://www.apache.org/licenses/LICENSE-2.0",
    ),
    SoftwareCredit(
        "Kotlin 2.2.10",
        "Kotlin language and Kotlin Compose Gradle plugin. Apache License 2.0.\n" +
            "https://kotlinlang.org/\nhttps://www.apache.org/licenses/LICENSE-2.0",
    ),
    SoftwareCredit(
        "JUnit 4.13.2",
        "Unit test framework. Eclipse Public License 1.0.\nhttps://junit.org/junit4/",
    ),
    SoftwareCredit(
        "Android Gradle Plugin 9.5.0 and Gradle 9.6.0",
        "Build tools; not packaged in the app. Apache License 2.0.\n" +
            "https://developer.android.com/build\nhttps://gradle.org/\n" +
            "https://www.apache.org/licenses/LICENSE-2.0",
    ),
    SoftwareCredit(
        "Android SDK HID and local-network APIs",
        "Platform APIs used for user-authorized Joy-Con HID access and console connections. " +
            "Provided by Android; not bundled in the app.\nhttps://developer.android.com/",
    ),
)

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
    private var hidScanRequested = false
    private var consoleAddress by mutableStateOf("")
    private var showSoftwareCredits by mutableStateOf(false)
    private var pairingStatuses by mutableStateOf<Map<String, String>>(emptyMap())
    private var pendingPairingRequest: Pair<String, String>? = null
    private lateinit var pairingClient: FastPairingClient
    private val localNetworkPermissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val request = pendingPairingRequest
            pendingPairingRequest = null
            if (request != null) {
                if (granted) {
                    pairingClient.connect(request.first, request.second)
                } else {
                    setPairingStatus(
                        request.first,
                        "Pairing blocked: allow JoyDance local network access in Android Settings, then retry.",
                    )
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consoleAddress = savedInstanceState?.getString(CONSOLE_ADDRESS_STATE_KEY).orEmpty()
        pairingClient = FastPairingClient { deviceId, status ->
            runOnUiThread { setPairingStatus(deviceId, status) }
        }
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
                        if (showSoftwareCredits) {
                            item {
                                Button(onClick = { showSoftwareCredits = false }) {
                                    Text("Back to JoyDance")
                                }
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        "Software Credits",
                                        style = MaterialTheme.typography.headlineMedium,
                                    )
                                    Text(
                                        "JoyDance is an independent project and is not affiliated " +
                                            "with or endorsed by Ubisoft or Nintendo. The JoyDance " +
                                            "and WebHID projects are credited as references; their " +
                                            "source code is not included in this Android app.",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            items(softwareCredits, key = { it.name }) { credit ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(
                                        Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            credit.name,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            credit.attribution,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        } else {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("JoyDance", style = MaterialTheme.typography.headlineMedium)
                                    Text(
                                        "Pair original Joy-Cons in Android Bluetooth settings. " +
                                            "Fast pairing and multi-controller HID diagnostics are experimental.",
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
                                        "Fast console pairing",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    OutlinedTextField(
                                        value = consoleAddress,
                                        onValueChange = { consoleAddress = it },
                                        label = { Text("Console private IP address") },
                                        placeholder = { Text("192.168.1.20") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        "Open Just Dance's phone pairing screen. Enter the console's " +
                                            "private IP address; phone and console must be on the same Wi-Fi/LAN.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        "Raw Joy-Con HID motion",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(hidStatus, style = MaterialTheme.typography.bodyMedium)
                                    Button(onClick = ::requestHidAccess) {
                                        Text("Check HID access and scan")
                                    }
                                    Text(
                                        "If access is disabled, allow JoyDance in Android Settings " +
                                            "under Special app access, then return here. Each Joy-Con stays separate.",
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
                                        val pairingStatus = pairingStatuses[device.uniqueId]
                                        if (pairingStatus != null) {
                                            Text(
                                                "Fast pairing: $pairingStatus",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                        val pairingActive =
                                            pairingStatus?.startsWith("Connecting") == true ||
                                                pairingStatus?.startsWith("Connected;") == true ||
                                                pairingStatus?.startsWith("Connected to") == true
                                        Button(
                                            onClick = {
                                                if (pairingActive) {
                                                    pairingClient.disconnect(device.uniqueId)
                                                } else {
                                                    connectJoyConToConsole(device.uniqueId)
                                                }
                                            },
                                        ) {
                                            Text(if (pairingActive) "Disconnect" else "Pair with console")
                                        }
                                    }
                                }
                            }
                            item {
                                Button(onClick = { showSoftwareCredits = true }) {
                                    Text("Software Credits")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(CONSOLE_ADDRESS_STATE_KEY, consoleAddress)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        refreshControllers()
        if (hidScanRequested) startHidAccess()
    }

    override fun onDestroy() {
        inputManager.unregisterInputDeviceListener(this)
        hidAccess?.close()
        pairingClient.close()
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

    private fun requestHidAccess() {
        if (Build.VERSION.SDK_INT < ANDROID_HID_API) {
            hidStatus = "Raw HID reports require Android 17 (API 37) or newer."
            return
        }
        hidScanRequested = true
        startHidAccess()
    }

    private fun connectJoyConToConsole(deviceId: String) {
        val address = consoleAddress.trim()
        if (!isPrivateIpv4Address(address)) {
            setPairingStatus(
                deviceId,
                "Pairing failed: enter the console's private IPv4 address (for example 192.168.1.20).",
            )
            return
        }

        if (
            Build.VERSION.SDK_INT >= ANDROID_HID_API &&
            checkSelfPermission(ACCESS_LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPairingRequest = deviceId to address
            localNetworkPermissionRequest.launch(ACCESS_LOCAL_NETWORK_PERMISSION)
            return
        }
        pairingClient.connect(deviceId, address)
    }

    private fun setPairingStatus(deviceId: String, status: String) {
        pairingStatuses = pairingStatuses + (deviceId to status)
    }

    private fun startHidAccess() {
        if (
            Build.VERSION.SDK_INT < ANDROID_HID_API ||
            Build.VERSION.SDK_INT_FULL < ANDROID_HID_API_37_2
        ) {
            hidStatus =
                "This prototype needs Android 17 API 37.2 or newer for live HID report events."
            return
        }

        hidAccess?.close()
        hidAccess = AndroidHidAccess(
            context = this,
            onStateChanged = { status, devices ->
                runOnUiThread {
                    hidStatus = status
                    val connectedIds = devices.mapTo(mutableSetOf()) { it.uniqueId }
                    (hidControllers.map { it.uniqueId } - connectedIds).forEach { removedId ->
                        pairingClient.disconnect(removedId)
                        pairingStatuses = pairingStatuses - removedId
                    }
                    hidControllers = devices
                }
            },
            onMotionSamples = pairingClient::addMotionSamples,
        ).also { it.start() }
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
