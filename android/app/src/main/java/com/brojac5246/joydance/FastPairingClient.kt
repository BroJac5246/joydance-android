package com.brojac5246.joydance

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

internal fun isPrivateIpv4Address(address: String): Boolean {
    val parts = address.split('.')
    if (parts.size != 4) return false

    val octets = ArrayList<Int>(4)
    for (part in parts) {
        if (
            part.isEmpty() ||
            part.length > 3 ||
            (part.length > 1 && part.startsWith('0')) ||
            part.any { !it.isDigit() }
        ) {
            return false
        }
        octets += part.toIntOrNull() ?: return false
    }
    if (octets.any { it !in 0..255 }) return false

    return when {
        octets[0] == 10 -> true
        octets[0] == 192 && octets[1] == 168 -> true
        octets[0] == 172 && octets[1] in 16..31 -> true
        else -> false
    }
}

class FastPairingClient(
    private val onStateChanged: (String, String) -> Unit,
) {
    private class Session(val deviceId: String) {
        @Volatile
        var socket: WebSocket? = null

        @Volatile
        var handshakeTimeout: ScheduledFuture<*>? = null

        @Volatile
        var scoringFlush: ScheduledFuture<*>? = null

        @Volatile
        var scoringEnabled = false

        val scoringLock = Any()
        val scoringBuffer = ScoringDataBuffer()
    }

    private val sessions = ConcurrentHashMap<String, Session>()
    private val timeoutExecutor = Executors.newSingleThreadScheduledExecutor()
    private val httpClient = createHttpClient()

    fun connect(deviceId: String, consoleAddress: String) {
        if (!isPrivateIpv4Address(consoleAddress)) {
            onStateChanged(
                deviceId,
                "Pairing failed: enter the console's private IPv4 address.",
            )
            return
        }

        disconnect(deviceId, publishStatus = false)
        val session = Session(deviceId)
        sessions[deviceId] = session
        onStateChanged(deviceId, "Connecting to console at $consoleAddress...")

        val request = Request.Builder()
            .url("wss://$consoleAddress:8080/smartphone")
            .header("Sec-WebSocket-Protocol", "v2.phonescoring.jd.ubisoft.com")
            .build()

        try {
            session.socket = httpClient.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (!isCurrent(session)) {
                            webSocket.close(1000, "Pairing cancelled")
                            return
                        }
                        onStateChanged(deviceId, "Connected; completing game handshake...")
                        session.handshakeTimeout = timeoutExecutor.schedule({
                            failSession(session, "The console did not complete the pairing handshake.")
                        }, HANDSHAKE_TIMEOUT_SECONDS, TimeUnit.SECONDS)

                        val hello = JSONObject()
                            .put(
                                "root",
                                JSONObject()
                                    .put("__class", "JD_PhoneDataCmdHandshakeHello")
                                    .put("accelAcquisitionFreqHz", 200.0)
                                    .put("accelAcquisitionLatency", 0.0)
                                    .put("accelMaxRange", 8.0),
                            )
                        if (!webSocket.send(hello.toString())) {
                            failSession(session, "Could not send the pairing handshake.")
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (!isCurrent(session)) return
                        try {
                            handleMessage(session, webSocket, JSONObject(text))
                        } catch (error: JSONException) {
                            failSession(
                                session,
                                "The console sent an invalid pairing response: ${error.message}",
                            )
                        }
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        error: Throwable,
                        response: Response?,
                    ) {
                        failSession(
                            session,
                            "Pairing failed: ${error.message ?: "connection error"}",
                        )
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        finishSession(session, "Console disconnected.")
                    }
                },
            )
        } catch (error: IllegalArgumentException) {
            failSession(session, "Could not connect to the console: ${error.message}")
        }
    }

    fun disconnect(deviceId: String) = disconnect(deviceId, publishStatus = true)

    fun addMotionSamples(deviceId: String, samples: List<JoyConAcceleration>) {
        val session = sessions[deviceId] ?: return
        synchronized(session.scoringLock) {
            if (session.scoringEnabled && isCurrent(session)) {
                session.scoringBuffer.addAll(samples)
            }
        }
    }

    private fun disconnect(deviceId: String, publishStatus: Boolean) {
        val session = sessions.remove(deviceId)
        session?.handshakeTimeout?.cancel(true)
        stopScoring(session)
        session?.socket?.close(1000, "Disconnected by user")
        if (publishStatus) onStateChanged(deviceId, "Disconnected.")
    }

    fun close() {
        val deviceIds = sessions.keys.toList()
        deviceIds.forEach { disconnect(it, publishStatus = false) }
        timeoutExecutor.shutdownNow()
        httpClient.dispatcher.executorService.shutdown()
        httpClient.connectionPool.evictAll()
    }

    private fun handleMessage(
        session: Session,
        webSocket: WebSocket,
        message: JSONObject,
    ) {
        val payload = message.optJSONObject("root") ?: message
        when (payload.optString("__class")) {
            "JD_PhoneDataCmdHandshakeContinue" -> {
                val phoneId = payload.opt("phoneID")
                    ?: throw JSONException("Handshake response is missing phoneID")
                if (phoneId == JSONObject.NULL) {
                    throw JSONException("Handshake response has an empty phoneID")
                }
                sendMessage(webSocket, "JD_PhoneDataCmdSync", "phoneID", phoneId)
            }

            "JD_PhoneDataCmdSyncEnd" -> {
                val phoneId = payload.opt("phoneID")
                    ?: throw JSONException("Sync response is missing phoneID")
                if (phoneId == JSONObject.NULL) {
                    throw JSONException("Sync response has an empty phoneID")
                }
                sendMessage(webSocket, "JD_PhoneDataCmdSyncEnd", "phoneID", phoneId)
                session.handshakeTimeout?.cancel(false)
                onStateChanged(session.deviceId, "Connected to Just Dance.")
            }

            "JD_EnableAccelValuesSending_ConsoleCommandData" -> startScoring(session)
            "JD_DisableAccelValuesSending_ConsoleCommandData" -> {
                stopScoring(session)
                if (isCurrent(session)) {
                    onStateChanged(session.deviceId, "Connected to Just Dance. Scoring paused.")
                }
            }
        }
    }

    private fun startScoring(session: Session) {
        synchronized(session.scoringLock) {
            if (!isCurrent(session) || session.scoringEnabled) return
            session.scoringBuffer.reset()
            session.scoringEnabled = true
            session.scoringFlush = timeoutExecutor.scheduleAtFixedRate(
                { flushScoringData(session) },
                SCORING_FRAME_MILLIS,
                SCORING_FRAME_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            onStateChanged(session.deviceId, "Connected to Just Dance. Sending scoring motion.")
        }
    }

    private fun stopScoring(session: Session?) {
        if (session == null) return
        synchronized(session.scoringLock) {
            session.scoringEnabled = false
            session.scoringFlush?.cancel(false)
            session.scoringFlush = null
            session.scoringBuffer.clear()
        }
    }

    private fun flushScoringData(session: Session) {
        val batch = synchronized(session.scoringLock) {
            if (!session.scoringEnabled || !isCurrent(session)) {
                null
            } else {
                session.scoringBuffer.takeBatch(MAX_SCORING_SAMPLES_PER_MESSAGE)
            }
        } ?: return

        val webSocket = session.socket ?: return
        val accelerations = org.json.JSONArray()
        batch.samples.forEach { sample ->
            accelerations.put(
                org.json.JSONArray()
                    .put(sample.x)
                    .put(sample.y)
                    .put(sample.z),
            )
        }
        val message = JSONObject()
            .put(
                "root",
                JSONObject()
                    .put("__class", "JD_PhoneScoringData")
                    .put("accelData", accelerations)
                    .put("timeStamp", batch.timestamp),
            )

        if (!webSocket.send(message.toString())) {
            failSession(session, "Could not send motion scoring data.")
        }
    }

    private fun sendMessage(
        webSocket: WebSocket,
        messageClass: String,
        key: String,
        value: Any,
    ) {
        val message = JSONObject()
            .put(
                "root",
                JSONObject()
                    .put("__class", messageClass)
                    .put(key, value),
            )
        if (!webSocket.send(message.toString())) {
            throw JSONException("Could not send $messageClass")
        }
    }

    private fun failSession(session: Session, reason: String) {
        if (!removeSession(session)) return
        session.handshakeTimeout?.cancel(true)
        stopScoring(session)
        session.socket?.cancel()
        onStateChanged(session.deviceId, reason)
    }

    private fun finishSession(session: Session, reason: String) {
        if (!removeSession(session)) return
        session.handshakeTimeout?.cancel(true)
        stopScoring(session)
        onStateChanged(session.deviceId, reason)
    }

    private fun removeSession(session: Session): Boolean =
        sessions.remove(session.deviceId, session)

    private fun isCurrent(session: Session): Boolean =
        sessions[session.deviceId] === session

    private fun createHttpClient(): OkHttpClient {
        // The console uses a self-signed certificate; connection targets are restricted to private IPv4 addresses.
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private companion object {
        const val CONNECT_TIMEOUT_SECONDS = 10L
        const val HANDSHAKE_TIMEOUT_SECONDS = 20L
        const val MAX_SCORING_SAMPLES_PER_MESSAGE = 10
        const val SCORING_FRAME_MILLIS = 45L
    }
}
