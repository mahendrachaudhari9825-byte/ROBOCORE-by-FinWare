package com.example.devices

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL

data class SsdpDiscoveryResponse(
    val hostIp: String,
    val locationUrl: String,
    val serverHeader: String,
    val stHeader: String,
    val usn: String
)

data class UpnpDeviceDescription(
    val friendlyName: String,
    val manufacturer: String,
    val modelName: String,
    val dialApplicationUrl: String?,
    val avTransportControlUrl: String?,
    val renderingControlUrl: String?,
    val serverHeader: String
)

data class ProtocolActionResult(
    val succeeded: Boolean,
    val verified: Boolean,
    val message: String,
    val httpCode: Int = -1
)

class SsdpDialClient {

    suspend fun discoverSsdpEndpoints(timeoutMs: Int = 2200): List<SsdpDiscoveryResponse> =
        withContext(Dispatchers.IO) {
            val found = linkedMapOf<String, SsdpDiscoveryResponse>()
            val queries = listOf(
                "urn:dial-multiscreen-org:service:dial:1",
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "ssdp:all"
            )
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply {
                    soTimeout = 450
                    broadcast = true
                }
                val group = InetAddress.getByName("239.255.255.250")
                for (st in queries) {
                    val msg = buildString {
                        append("M-SEARCH * HTTP/1.1\r\n")
                        append("HOST: 239.255.255.250:1900\r\n")
                        append("MAN: \"ssdp:discover\"\r\n")
                        append("MX: 1\r\n")
                        append("ST: ").append(st).append("\r\n\r\n")
                    }.toByteArray(Charsets.UTF_8)
                    val pkt = DatagramPacket(msg, msg.size, group, 1900)
                    socket.send(pkt)
                }

                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val respPkt = DatagramPacket(buf, buf.size)
                        socket.receive(respPkt)
                        val raw = String(respPkt.data, 0, respPkt.length, Charsets.UTF_8)
                        val parsed = parseSsdpPacket(respPkt.address.hostAddress.orEmpty(), raw)
                        if (parsed != null) {
                            val key = "${parsed.hostIp}|${parsed.locationUrl}"
                            found[key] = parsed
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue until total discovery deadline expires
                    }
                }
            } catch (_: Exception) {
                // Network or Wi-Fi unavailable
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
            found.values.toList()
        }

    fun parseSsdpPacket(hostIp: String, raw: String): SsdpDiscoveryResponse? {
        var location = ""
        var server = ""
        var st = ""
        var usn = ""
        raw.lineSequence().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                when (key) {
                    "location" -> location = value
                    "server" -> server = value
                    "st" -> st = value
                    "usn" -> usn = value
                }
            }
        }
        if (location.isBlank() && hostIp.isBlank()) return null
        return SsdpDiscoveryResponse(
            hostIp = hostIp,
            locationUrl = location,
            serverHeader = server,
            stHeader = st,
            usn = usn
        )
    }

    suspend fun fetchDeviceDescription(locationUrl: String): UpnpDeviceDescription? =
        withContext(Dispatchers.IO) {
            if (locationUrl.isBlank()) return@withContext null
            var conn: HttpURLConnection? = null
            try {
                val url = URL(locationUrl)
                conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1800
                    readTimeout = 2000
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code !in 200..299) return@withContext null

                val appUrlHeader = conn.getHeaderField("Application-URL")?.trim()?.takeIf { it.isNotBlank() }
                val serverHeader = conn.getHeaderField("Server").orEmpty()
                val xml = conn.inputStream.bufferedReader().use { it.readText() }
                parseUpnpXml(
                    baseUrl = "${url.protocol}://${url.host}:${if (url.port > 0) url.port else url.defaultPort}",
                    xml = xml,
                    dialHeaderUrl = appUrlHeader,
                    serverHeader = serverHeader
                )
            } catch (_: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }

    fun parseUpnpXml(
        baseUrl: String,
        xml: String,
        dialHeaderUrl: String?,
        serverHeader: String
    ): UpnpDeviceDescription? = try {
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser().apply { setInput(StringReader(xml)) }
        var friendlyName = ""
        var manufacturer = ""
        var modelName = ""
        var currentServiceType = ""
        var avTransportUrl: String? = null
        var renderingControlUrl: String? = null

        var tag = ""
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> tag = parser.name.lowercase()
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        when (tag) {
                            "friendlyname" -> if (friendlyName.isEmpty()) friendlyName = text
                            "manufacturer" -> if (manufacturer.isEmpty()) manufacturer = text
                            "modelname" -> if (modelName.isEmpty()) modelName = text
                            "servicetype" -> currentServiceType = text
                            "controlurl" -> {
                                val resolved = resolveControlUrl(baseUrl, text)
                                if (currentServiceType.contains("AVTransport", ignoreCase = true)) {
                                    avTransportUrl = resolved
                                } else if (currentServiceType.contains("RenderingControl", ignoreCase = true)) {
                                    renderingControlUrl = resolved
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> tag = ""
            }
            eventType = parser.next()
        }
        UpnpDeviceDescription(
            friendlyName = friendlyName.ifBlank { "Network Smart TV" },
            manufacturer = manufacturer.ifBlank { "Unknown" },
            modelName = modelName.ifBlank { "Smart TV" },
            dialApplicationUrl = dialHeaderUrl,
            avTransportControlUrl = avTransportUrl,
            renderingControlUrl = renderingControlUrl,
            serverHeader = serverHeader
        )
    } catch (_: Exception) {
        null
    }

    private fun resolveControlUrl(baseUrl: String, path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val cleanBase = baseUrl.trimEnd('/')
        val cleanPath = if (path.startsWith('/')) path else "/$path"
        return "$cleanBase$cleanPath"
    }

    suspend fun probeTcpPort(host: String, port: Int, timeoutMs: Int = 450): Boolean =
        withContext(Dispatchers.IO) {
            if (host.isBlank() || port <= 0) return@withContext false
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

    suspend fun probeDialBaseUrl(host: String): String? = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "http://$host:8008/apps",
            "http://$host:56789/apps",
            "http://$host:8080/ws/apps",
            "http://$host:36255/apps"
        )
        for (urlStr in candidates) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$urlStr/YouTube").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 900
                    readTimeout = 900
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                if (code in 200..404 && code != 400) {
                    return@withContext urlStr
                }
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    suspend fun launchDialApp(
        dialBaseUrl: String,
        appId: String,
        payload: String? = null
    ): ProtocolActionResult = withContext(Dispatchers.IO) {
        if (dialBaseUrl.isBlank()) {
            return@withContext ProtocolActionResult(false, false, "DIAL Application-URL is not available on this TV.")
        }
        val targetUrl = "${dialBaseUrl.trimEnd('/')}/$appId"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2200
                readTimeout = 2500
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            }
            val bytes = (payload ?: "").toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code in 200..299) {
                // Verify via GET if DIAL reports state
                val verified = checkDialAppRunning(dialBaseUrl, appId)
                ProtocolActionResult(
                    succeeded = true,
                    verified = verified,
                    message = if (verified) {
                        "$appId launched and verified running via DIAL (HTTP $code)."
                    } else {
                        "$appId launch accepted via DIAL (HTTP $code); awaiting TV confirmation."
                    },
                    httpCode = code
                )
            } else {
                ProtocolActionResult(
                    succeeded = false,
                    verified = false,
                    message = "TV rejected DIAL launch for $appId (HTTP $code).",
                    httpCode = code
                )
            }
        } catch (e: Exception) {
            ProtocolActionResult(
                succeeded = false,
                verified = false,
                message = "DIAL launch failed: ${e.localizedMessage ?: "Network unreachable"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun checkDialAppRunning(dialBaseUrl: String, appId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (dialBaseUrl.isBlank()) return@withContext false
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("${dialBaseUrl.trimEnd('/')}/$appId").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1500
                    readTimeout = 1500
                    requestMethod = "GET"
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    body.contains("<state>running</state>", ignoreCase = true) ||
                        body.contains("<state>starting</state>", ignoreCase = true)
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            } finally {
                conn?.disconnect()
            }
        }

    suspend fun sendUpnpSoapAction(
        controlUrl: String,
        serviceUrn: String,
        actionName: String,
        bodyArgsXml: String
    ): ProtocolActionResult = withContext(Dispatchers.IO) {
        if (controlUrl.isBlank()) {
            return@withContext ProtocolActionResult(false, false, "UPnP control URL not exposed by TV.")
        }
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:$actionName xmlns:u="$serviceUrn">
                  $bodyArgsXml
                </u:$actionName>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"$serviceUrn#$actionName\"")
            }
            conn.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val respBody = runCatching {
                conn.inputStream.bufferedReader().use { it.readText() }
            }.getOrDefault("")
            if (code in 200..299) {
                ProtocolActionResult(
                    succeeded = true,
                    verified = true,
                    message = "UPnP $actionName confirmed by TV (HTTP $code).",
                    httpCode = code
                )
            } else {
                ProtocolActionResult(
                    succeeded = false,
                    verified = false,
                    message = "TV refused UPnP $actionName (HTTP $code): ${respBody.take(120)}",
                    httpCode = code
                )
            }
        } catch (e: Exception) {
            ProtocolActionResult(
                succeeded = false,
                verified = false,
                message = "UPnP $actionName failed: ${e.localizedMessage ?: "Unreachable"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun getUpnpVolume(renderingControlUrl: String): Int? = withContext(Dispatchers.IO) {
        if (renderingControlUrl.isBlank()) return@withContext null
        val urn = "urn:schemas-upnp-org:service:RenderingControl:1"
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:GetVolume xmlns:u="$urn">
                  <InstanceID>0</InstanceID>
                  <Channel>Master</Channel>
                </u:GetVolume>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(renderingControlUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 1500
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"$urn#GetVolume\"")
            }
            conn.outputStream.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                Regex("<CurrentVolume>(\\d+)</CurrentVolume>", RegexOption.IGNORE_CASE)
                    .find(body)?.groupValues?.get(1)?.toIntOrNull()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
