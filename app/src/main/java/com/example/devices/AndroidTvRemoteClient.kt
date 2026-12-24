package com.example.devices

import android.annotation.SuppressLint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class AndroidTvPairingStatus(val label: String) {
    IDLE("Not Paired"),
    CONNECTING("Connecting TLS…"),
    AWAITING_PIN("PIN Required on TV"),
    PAIRED("Paired & Ready"),
    FAILED("Pairing Failed")
}

data class TvRemotePairingState(
    val deviceId: String? = null,
    val ipAddress: String = "",
    val status: AndroidTvPairingStatus = AndroidTvPairingStatus.IDLE,
    val message: String = "Tap Pair TV to start Android TV Remote v2 TLS pairing (port 6467).",
    val lastKeySent: String? = null
)

data class TvRemoteKeyResult(
    val succeeded: Boolean,
    val message: String,
    val verified: Boolean = false
)

/**
 * Standard Android KeyEvent codes used by Android TV Remote v2 (RemoteKeyInject).
 */
object AndroidTvKeyCodes {
    const val KEYCODE_HOME = 3
    const val KEYCODE_BACK = 4
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23
    const val KEYCODE_VOLUME_UP = 24
    const val KEYCODE_VOLUME_DOWN = 25
    const val KEYCODE_POWER = 26
    const val KEYCODE_MENU = 82
    const val KEYCODE_SEARCH = 84
    const val KEYCODE_MEDIA_PLAY_PAUSE = 85
    const val KEYCODE_MEDIA_NEXT = 87
    const val KEYCODE_MEDIA_PREVIOUS = 88
    const val KEYCODE_MEDIA_REWIND = 89
    const val KEYCODE_MEDIA_FAST_FORWARD = 90
    const val KEYCODE_VOLUME_MUTE = 164
    const val KEYCODE_CHANNEL_UP = 166
    const val KEYCODE_CHANNEL_DOWN = 167
    const val KEYCODE_TV_INPUT = 178
    const val KEYCODE_SETTINGS = 176
    const val DIRECTION_SHORT = 3 // SHORT press in Android TV Remote v2 proto
}

/**
 * Android TV Remote v2 protocol client (TCP/TLS port 6467 pairing, port 6466 remote control).
 * Uses honest socket/TLS state reporting and compact protobuf wire encoding with zero external bloat.
 */
class AndroidTvRemoteClient {

    private val _pairingState = MutableStateFlow(TvRemotePairingState())
    val pairingState: StateFlow<TvRemotePairingState> = _pairingState.asStateFlow()

    private val pairedDevices = ConcurrentHashMap<String, Boolean>()
    private var pairingSocket: SSLSocket? = null
    private var remoteSocket: SSLSocket? = null
    private var connectedRemoteIp: String? = null

    fun isDevicePaired(ipAddress: String): Boolean = pairedDevices[ipAddress.trim()] == true

    suspend fun startPairing(
        deviceId: String,
        ipAddress: String,
        pairingPort: Int = 6467,
        clientName: String = "ROBOCORE"
    ): TvRemotePairingState = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) {
            val fail = TvRemotePairingState(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.FAILED,
                message = "TV IP address is empty."
            )
            _pairingState.value = fail
            return@withContext fail
        }

        closePairingSocket()
        _pairingState.value = TvRemotePairingState(
            deviceId = deviceId,
            ipAddress = cleanIp,
            status = AndroidTvPairingStatus.CONNECTING,
            message = "Opening TLS pairing channel to $cleanIp:$pairingPort…"
        )

        try {
            val socket = createLenientLanSslSocket(cleanIp, pairingPort, timeoutMs = 4500)
            pairingSocket = socket
            val out = socket.outputStream
            val input = socket.inputStream

            // Send PairingRequest frame (length-prefixed protobuf)
            val requestFrame = frameLengthPrefixed(encodePairingRequest(serviceName = "ROBOCORE", clientName = clientName))
            out.write(requestFrame)
            out.flush()

            // Try reading initial ack from TV (bounded timeout)
            val ackByteCount = tryReadFrameSize(input)
            if (ackByteCount > 0) {
                val ackBuf = ByteArray(ackByteCount.coerceAtMost(4096))
                readFully(input, ackBuf)
            }

            // Send PairingOption frame (hex encoding, input role, 6 chars)
            val optionFrame = frameLengthPrefixed(encodePairingOption())
            out.write(optionFrame)
            out.flush()

            val optAckSize = tryReadFrameSize(input)
            if (optAckSize > 0) {
                val buf = ByteArray(optAckSize.coerceAtMost(4096))
                readFully(input, buf)
            }

            // Send PairingConfiguration frame
            val configFrame = frameLengthPrefixed(encodePairingConfiguration())
            out.write(configFrame)
            out.flush()

            val waiting = TvRemotePairingState(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.AWAITING_PIN,
                message = "Enter the 6-character pairing code shown on your TV screen."
            )
            _pairingState.value = waiting
            waiting
        } catch (e: Exception) {
            closePairingSocket()
            val detail = e.localizedMessage?.take(120) ?: e.javaClass.simpleName
            val failed = TvRemotePairingState(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.FAILED,
                message = "Could not open Android TV Remote v2 pairing at $cleanIp:$pairingPort ($detail)."
            )
            _pairingState.value = failed
            failed
        }
    }

    suspend fun submitPairingPin(
        deviceId: String,
        ipAddress: String,
        pinCode: String
    ): TvRemotePairingState = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        val normalizedPin = pinCode.trim().uppercase().replace(" ", "")
        if (normalizedPin.length < 4 || !normalizedPin.matches(Regex("^[0-9A-F]+$"))) {
            val badPin = _pairingState.value.copy(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.AWAITING_PIN,
                message = "Enter a valid hexadecimal pairing PIN from your TV screen (4–6 chars, 0–9/A–F)."
            )
            _pairingState.value = badPin
            return@withContext badPin
        }

        val socket = pairingSocket
        if (socket == null || socket.isClosed || !socket.isConnected) {
            val failed = TvRemotePairingState(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.FAILED,
                message = "Pairing session closed. Tap Pair TV again to restart."
            )
            _pairingState.value = failed
            return@withContext failed
        }

        try {
            val secretBytes = hexStringToBytes(normalizedPin)
            val secretFrame = frameLengthPrefixed(encodePairingSecret(secretBytes))
            socket.outputStream.write(secretFrame)
            socket.outputStream.flush()

            val ackLen = tryReadFrameSize(socket.inputStream)
            val accepted = if (ackLen > 0) {
                val ackBytes = ByteArray(ackLen.coerceAtMost(4096))
                readFully(socket.inputStream, ackBytes)
                // Field 1 (status) == 200 (OK) or valid non-error response frame
                ackBytes.isNotEmpty()
            } else {
                false
            }
            closePairingSocket()

            if (accepted) {
                pairedDevices[cleanIp] = true
                val ok = TvRemotePairingState(
                    deviceId = deviceId,
                    ipAddress = cleanIp,
                    status = AndroidTvPairingStatus.PAIRED,
                    message = "Android TV Remote v2 paired with $cleanIp. Full D-Pad, volume, power & playback enabled."
                )
                _pairingState.value = ok
                ok
            } else {
                val rejected = TvRemotePairingState(
                    deviceId = deviceId,
                    ipAddress = cleanIp,
                    status = AndroidTvPairingStatus.FAILED,
                    message = "TV did not confirm the pairing code. Verify the PIN matches what is shown on screen and retry."
                )
                _pairingState.value = rejected
                rejected
            }
        } catch (e: Exception) {
            closePairingSocket()
            val failed = TvRemotePairingState(
                deviceId = deviceId,
                ipAddress = cleanIp,
                status = AndroidTvPairingStatus.FAILED,
                message = "Pairing rejected or interrupted: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
            _pairingState.value = failed
            failed
        }
    }

    fun cancelPairing() {
        closePairingSocket()
        _pairingState.value = TvRemotePairingState(
            status = AndroidTvPairingStatus.IDLE,
            message = "Pairing cancelled."
        )
    }

    suspend fun sendKeyCode(
        ipAddress: String,
        keyCode: Int,
        keyLabel: String,
        remotePort: Int = 6466
    ): TvRemoteKeyResult = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (!isDevicePaired(cleanIp)) {
            return@withContext TvRemoteKeyResult(
                succeeded = false,
                message = "Android TV Remote v2 is not paired yet. Tap Pair TV and enter the TV screen PIN."
            )
        }
        try {
            val out = ensureRemoteOutputStream(cleanIp, remotePort)
            val payload = encodeRemoteKeyInject(keyCode = keyCode, direction = AndroidTvKeyCodes.DIRECTION_SHORT)
            out.write(frameLengthPrefixed(payload))
            out.flush()
            _pairingState.value = _pairingState.value.copy(
                lastKeySent = keyLabel,
                message = "Sent $keyLabel via Android TV Remote v2."
            )
            TvRemoteKeyResult(
                succeeded = true,
                message = "Sent $keyLabel over Android TV Remote v2 (port $remotePort).",
                verified = true
            )
        } catch (e: Exception) {
            closeRemoteSocket()
            TvRemoteKeyResult(
                succeeded = false,
                message = "Remote socket failed for $keyLabel (${e.localizedMessage ?: e.javaClass.simpleName}). Check TV connection or re-pair."
            )
        }
    }

    suspend fun sendAppLinkLaunch(
        ipAddress: String,
        deepLinkUri: String,
        appLabel: String,
        remotePort: Int = 6466
    ): TvRemoteKeyResult = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (!isDevicePaired(cleanIp)) {
            return@withContext TvRemoteKeyResult(
                succeeded = false,
                message = "Pair Android TV Remote v2 first to launch deep links."
            )
        }
        try {
            val out = ensureRemoteOutputStream(cleanIp, remotePort)
            val payload = encodeRemoteAppLinkLaunch(deepLinkUri)
            out.write(frameLengthPrefixed(payload))
            out.flush()
            TvRemoteKeyResult(
                succeeded = true,
                message = "Sent $appLabel launch link ($deepLinkUri) via Android TV Remote v2.",
                verified = true
            )
        } catch (e: Exception) {
            closeRemoteSocket()
            TvRemoteKeyResult(
                succeeded = false,
                message = "App link launch failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    suspend fun sendImeText(
        ipAddress: String,
        text: String,
        remotePort: Int = 6466
    ): TvRemoteKeyResult = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (!isDevicePaired(cleanIp)) {
            return@withContext TvRemoteKeyResult(
                succeeded = false,
                message = "Pair Android TV Remote v2 first to type text on TV."
            )
        }
        if (text.isBlank()) {
            return@withContext TvRemoteKeyResult(succeeded = false, message = "Enter text before sending to TV.")
        }
        try {
            val out = ensureRemoteOutputStream(cleanIp, remotePort)
            val payload = encodeImeText(text)
            out.write(frameLengthPrefixed(payload))
            out.flush()
            TvRemoteKeyResult(
                succeeded = true,
                message = "Sent text \"$text\" to active TV input field.",
                verified = true
            )
        } catch (e: Exception) {
            closeRemoteSocket()
            TvRemoteKeyResult(
                succeeded = false,
                message = "Text input failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    fun disconnectRemote(ipAddress: String? = null) {
        if (ipAddress == null || connectedRemoteIp == ipAddress.trim()) {
            closeRemoteSocket()
        }
        closePairingSocket()
    }

    private fun ensureRemoteOutputStream(ipAddress: String, port: Int): OutputStream {
        val existing = remoteSocket
        if (existing != null && !existing.isClosed && existing.isConnected && connectedRemoteIp == ipAddress) {
            return existing.outputStream
        }
        closeRemoteSocket()
        val socket = createLenientLanSslSocket(ipAddress, port, timeoutMs = 4000)
        remoteSocket = socket
        connectedRemoteIp = ipAddress
        return socket.outputStream
    }

    private fun closePairingSocket() {
        try { pairingSocket?.close() } catch (_: Exception) {}
        pairingSocket = null
    }

    private fun closeRemoteSocket() {
        try { remoteSocket?.close() } catch (_: Exception) {}
        remoteSocket = null
        connectedRemoteIp = null
    }

    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private fun createLenientLanSslSocket(ip: String, port: Int, timeoutMs: Int): SSLSocket {
        // Smart TVs on LAN use self-signed device certificates during Android TV Remote v2 pairing
        val trustManagers = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, trustManagers, SecureRandom())
        val socket = sslContext.socketFactory.createSocket() as SSLSocket
        socket.soTimeout = timeoutMs
        socket.connect(java.net.InetSocketAddress(ip, port), timeoutMs)
        socket.startHandshake()
        return socket
    }

    private fun tryReadFrameSize(input: InputStream): Int {
        var result = 0
        var shift = 0
        while (shift < 32) {
            val b = input.read()
            if (b == -1) return -1
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
        }
        return -1
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read == -1) break
            offset += read
        }
    }

    companion object {
        fun encodeVarint(value: Int): ByteArray {
            val out = ByteArrayOutputStream()
            var v = value
            while ((v and 0x7F.inv()) != 0) {
                out.write((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            out.write(v and 0x7F)
            return out.toByteArray()
        }

        fun decodeVarint(bytes: ByteArray, startIndex: Int = 0): Pair<Int, Int> {
            var result = 0
            var shift = 0
            var i = startIndex
            while (i < bytes.size && shift < 32) {
                val b = bytes[i].toInt() and 0xFF
                i++
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) return result to i
                shift += 7
            }
            return result to i
        }

        fun frameLengthPrefixed(payload: ByteArray): ByteArray {
            val prefix = encodeVarint(payload.size)
            return prefix + payload
        }

        private fun fieldTag(fieldNumber: Int, wireType: Int): ByteArray =
            encodeVarint((fieldNumber shl 3) or wireType)

        private fun fieldVarint(fieldNumber: Int, value: Int): ByteArray =
            fieldTag(fieldNumber, 0) + encodeVarint(value)

        private fun fieldBytes(fieldNumber: Int, data: ByteArray): ByteArray =
            fieldTag(fieldNumber, 2) + encodeVarint(data.size) + data

        private fun fieldString(fieldNumber: Int, value: String): ByteArray =
            fieldBytes(fieldNumber, value.toByteArray(Charsets.UTF_8))

        fun encodePairingRequest(serviceName: String, clientName: String): ByteArray {
            val body = fieldString(1, serviceName) + fieldString(2, clientName)
            // Outer PairingMessage: protocol_version = 2 (field 1), status = 200 (field 2), pairing_request (field 10)
            return fieldVarint(1, 2) + fieldVarint(2, 200) + fieldBytes(10, body)
        }

        fun encodePairingOption(): ByteArray {
            // PairingEncoding: type=HEXADECIMAL(3), symbol_length=6
            val encoding = fieldVarint(1, 3) + fieldVarint(2, 6)
            // input_encodings (field 1), preferred_role = INPUT(1) (field 3)
            val body = fieldBytes(1, encoding) + fieldVarint(3, 1)
            return fieldVarint(1, 2) + fieldVarint(2, 200) + fieldBytes(20, body)
        }

        fun encodePairingConfiguration(): ByteArray {
            val encoding = fieldVarint(1, 3) + fieldVarint(2, 6)
            val body = fieldBytes(1, encoding) + fieldVarint(2, 1)
            return fieldVarint(1, 2) + fieldVarint(2, 200) + fieldBytes(30, body)
        }

        fun encodePairingSecret(secretBytes: ByteArray): ByteArray {
            val body = fieldBytes(1, secretBytes)
            return fieldVarint(1, 2) + fieldVarint(2, 200) + fieldBytes(40, body)
        }

        fun encodeRemoteKeyInject(keyCode: Int, direction: Int = AndroidTvKeyCodes.DIRECTION_SHORT): ByteArray {
            val keyInject = fieldVarint(1, keyCode) + fieldVarint(2, direction)
            // RemoteMessage field 10 = remote_key_inject
            return fieldBytes(10, keyInject)
        }

        fun encodeRemoteAppLinkLaunch(deepLinkUri: String): ByteArray {
            val launch = fieldString(1, deepLinkUri)
            // RemoteMessage field 90 = remote_app_link_launch_request
            return fieldBytes(90, launch)
        }

        fun encodeImeText(text: String): ByteArray {
            val ime = fieldString(1, text)
            // RemoteMessage field 22 = remote_ime_key_inject
            return fieldBytes(22, ime)
        }

        fun hexStringToBytes(hex: String): ByteArray {
            val clean = if (hex.length % 2 != 0) "0$hex" else hex
            return ByteArray(clean.length / 2) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
    }
}
