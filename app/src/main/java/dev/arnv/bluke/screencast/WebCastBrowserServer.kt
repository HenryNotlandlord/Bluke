package dev.arnv.bluke.screencast

import android.content.Context
import android.util.Base64
import android.util.Log
import dev.arnv.bluke.R
import org.json.JSONObject
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.BindException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class WebCastSenderConfig(
    val audioEnabled: Boolean = false,
    val qualityIndex: Int = 1,
    val frameRateIndex: Int = 1,
    val lightTheme: Boolean = false,
)

/**
 * HTTPS + WebSocket server for casting from this Android device to a browser page.
 * The receiver page (for example on an iPad) opens the HTTPS address and receives JPEG
 * video frames and PCM audio frames from the Android sender over /ws.
 */
class WebCastBrowserServer(
    private val context: Context,
    private val port: Int,
    initialConfig: WebCastSenderConfig,
    private val listener: Listener,
) {
    interface Listener {
        fun onListening()
        fun onClientConnected(connected: Boolean)
        fun onError(message: String)
        fun onTouch(action: String, x: Float, y: Float) {}
        fun isTouchEnabled(): Boolean = false
    }

    @Volatile
    private var config: WebCastSenderConfig = initialConfig

    @Volatile
    private var running = false
    private var serverSocket: SSLServerSocket? = null
    private var acceptThread: Thread? = null
    private val connections = Collections.synchronizedSet(mutableSetOf<Socket>())
    @Volatile
    private var clientConnection: WebSocketConnection? = null
    private val castingNotification = AtomicBoolean(false)

    fun start() {
        if (running) return
        running = true
        activeInstance = this
        acceptThread = Thread({ runServer() }, "BlukeWebCastBrowserServer").apply { start() }
    }

    fun updateConfig(newConfig: WebCastSenderConfig) {
        config = newConfig
        clientConnection?.sendText(configJson(newConfig))
    }

    fun hasClient(): Boolean = clientConnection?.closed == false

    /** Sends phone clipboard text over the existing WebSocket text channel (not the frame channel). */
    fun sendClipboard(text: String): Boolean = sendJsonText("clipboard", text)

    /** Sends locally confirmed or voice text to the browser receiver over the text channel. */
    fun sendBridgeText(text: String): Boolean = sendJsonText("bridge_text", text)

    private fun sendJsonText(type: String, text: String): Boolean {
        val connection = clientConnection ?: return false
        if (connection.closed) return false
        return try {
            connection.sendText(
                JSONObject().put("type", type).put("text", text).toString()
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun publishVideo(jpeg: ByteArray, timestampUs: Long) {
        val connection = clientConnection ?: return
        if (connection.closed) return
        if (castingNotification.compareAndSet(false, true)) {
            // Connection state is reported by the listener when the client connects.
        }
        try {
            connection.sendBinary(WebCastProtocol.buildVideoMessage(jpeg, timestampUs))
        } catch (error: Exception) {
            Log.w(TAG, "Unable to send video frame to browser", error)
            connection.close()
        }
    }

    fun publishAudio(format: ScreenCastAudioFormat, timestampUs: Long, data: ByteArray) {
        val connection = clientConnection ?: return
        if (connection.closed) return
        try {
            connection.sendBinary(WebCastProtocol.buildAudioMessage(format, timestampUs, data))
        } catch (error: Exception) {
            Log.w(TAG, "Unable to send audio frame to browser", error)
            connection.close()
        }
    }

    fun stop() {
        if (activeInstance === this) activeInstance = null
        if (!running) return
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        val connection = clientConnection
        clientConnection = null
        connection?.close()
        synchronized(connections) {
            connections.toList().forEach { socket ->
                try {
                    socket.close()
                } catch (_: Exception) {
                }
            }
            connections.clear()
        }
        val thread = acceptThread
        acceptThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(700)
            } catch (_: InterruptedException) {
            }
        }
        castingNotification.set(false)
        listener.onClientConnected(false)
    }

    private fun runServer() {
        var server: SSLServerSocket? = null
        try {
            val sslContext = createSslContext()
            server = sslContext.serverSocketFactory.createServerSocket() as SSLServerSocket
            server.reuseAddress = true
            server.bind(InetSocketAddress(port))
            serverSocket = server
            if (!running) return
            listener.onListening()
            while (running) {
                val socket = try {
                    server.accept() as SSLSocket
                } catch (error: Exception) {
                    if (running) Log.w(TAG, "Web cast browser accept failed", error)
                    break
                }
                if (!running) {
                    closeQuietly(socket)
                    break
                }
                connections.add(socket)
                Thread({ handleConnection(socket) }, "BlukeWebBrowserConn").start()
            }
        } catch (_: BindException) {
            Log.e(TAG, "Web cast browser port $port is already in use")
            if (running) listener.onError(context.getString(R.string.screen_cast_web_port_unavailable, port))
        } catch (error: Exception) {
            if (running) {
                Log.e(TAG, "Web cast browser server failed", error)
                listener.onError(context.getString(R.string.screen_cast_web_error))
            }
        } finally {
            try {
                server?.close()
            } catch (_: Exception) {
            }
            if (serverSocket === server) serverSocket = null
            val wasRunning = running
            running = false
            synchronized(connections) {
                connections.toList().forEach { socket ->
                    try {
                        socket.close()
                    } catch (_: Exception) {
                    }
                }
                connections.clear()
            }
            val connection = clientConnection
            clientConnection = null
            connection?.close()
            if (activeInstance === this) activeInstance = null
            if (wasRunning) listener.onClientConnected(false)
        }
    }

    private fun createSslContext(): SSLContext {
        val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
        keyPairGenerator.initialize(2048, SecureRandom())
        val keyPair = keyPairGenerator.generateKeyPair()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 24L * 60 * 60 * 1000)
        val notAfter = Date(now + 3650L * 24 * 60 * 60 * 1000)
        val subject = X500Name("CN=Bluke Web Cast, O=Bluke")
        val serial = BigInteger(64, SecureRandom()).abs().add(BigInteger.ONE)
        val builder = JcaX509v3CertificateBuilder(subject, serial, notBefore, notAfter, subject, keyPair.public)
        val names = mutableListOf<GeneralName>()
        names.add(GeneralName(GeneralName.dNSName, "localhost"))
        names.add(GeneralName(GeneralName.iPAddress, "127.0.0.1"))
        localIpv4Addresses().forEach { address ->
            try {
                names.add(GeneralName(GeneralName.iPAddress, address))
            } catch (_: Exception) {
            }
        }
        builder.addExtension(Extension.subjectAlternativeName, false, GeneralNames(names.toTypedArray()))
        val signer = JcaContentSignerBuilder("SHA256WithRSA").build(keyPair.private)
        val certificate = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        val password = "bluke-web-cast".toCharArray()
        val keyStore = KeyStore.getInstance("PKCS12")
        keyStore.load(null, null)
        keyStore.setKeyEntry("bluke", keyPair.private, password, arrayOf<X509Certificate>(certificate))
        val keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        keyManagerFactory.init(keyStore, password)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(keyManagerFactory.keyManagers, null, SecureRandom())
        return sslContext
    }

    private fun handleConnection(socket: Socket) {
        try {
            socket.soTimeout = HTTP_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val path = parts.getOrNull(1)?.substringBefore('?') ?: "/"
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val separator = line.indexOf(':')
                if (separator > 0) {
                    headers[line.substring(0, separator).trim().lowercase()] =
                        line.substring(separator + 1).trim()
                }
            }
            val isWebSocket = headers["upgrade"]?.equals("websocket", ignoreCase = true) == true
            if (path == "/ws" && isWebSocket) {
                val key = headers["sec-websocket-key"]
                if (key == null) {
                    writeHttpResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Missing key".toByteArray())
                    return
                }
                val accept = Base64.encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((key + WS_GUID).toByteArray(Charsets.US_ASCII)),
                    Base64.NO_WRAP,
                )
                val response = "HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: $accept\r\n\r\n"
                output.write(response.toByteArray(Charsets.US_ASCII))
                output.flush()
                socket.soTimeout = 0
                handleWebSocket(socket, input, output)
                return
            }
            if (method == "GET" && (path == "/" || path == "/index.html")) {
                val ip = localIpv4Addresses().firstOrNull() ?: "127.0.0.1"
                val html = buildHtml(ip, port, config)
                writeHttpResponse(output, 200, "OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
            } else if (path == "/favicon.ico") {
                writeHttpResponse(output, 204, "No Content", "image/x-icon", ByteArray(0))
            } else {
                writeHttpResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found".toByteArray())
            }
        } catch (error: Exception) {
            if (running) Log.w(TAG, "Web cast browser HTTP connection failed", error)
        } finally {
            connections.remove(socket)
            closeQuietly(socket)
        }
    }

    private fun handleWebSocket(socket: Socket, input: InputStream, output: OutputStream) {
        val connection = WebSocketConnection(socket, output)
        val previous = clientConnection
        clientConnection = connection
        if (previous != null && previous !== connection) previous.close()
        listener.onClientConnected(true)
        connection.sendText(configJson(config))
        try {
            while (running && !connection.closed) {
                val frame = readWebSocketMessage(input) ?: break
                when (frame.opcode) {
                    WS_OPCODE_CLOSE -> {
                        try {
                            connection.sendFrame(WS_OPCODE_CLOSE, ByteArray(0))
                        } catch (_: Exception) {
                        }
                        break
                    }
                    WS_OPCODE_PING -> {
                        try {
                            connection.sendFrame(WS_OPCODE_PONG, frame.payload)
                        } catch (_: Exception) {
                        }
                    }
                    WS_OPCODE_PONG, WS_OPCODE_BINARY -> Unit
                    WS_OPCODE_TEXT -> handleTextMessage(connection, frame.payload)
                }
            }
        } catch (error: Exception) {
            if (running) Log.w(TAG, "Web cast browser WebSocket ended", error)
        } finally {
            if (clientConnection === connection) {
                clientConnection = null
                castingNotification.set(false)
                listener.onClientConnected(false)
            }
            connection.close()
        }
    }

    private fun configJson(value: WebCastSenderConfig): String =
        "{\"type\":\"config\",\"audio\":${value.audioEnabled},\"quality\":${value.qualityIndex}," +
            "\"fps\":${value.frameRateIndex},\"mode\":\"receiver\",\"touch\":${listener.isTouchEnabled()}," +
            "\"theme\":${value.lightTheme}}"

    private fun handleTextMessage(connection: WebSocketConnection, payload: ByteArray) {
        try {
            val json = JSONObject(String(payload, Charsets.UTF_8))
            when (json.optString("type")) {
                "touch" -> {
                    val action = json.optString("action")
                    if (action == "down" || action == "move" || action == "up") {
                        val x = json.optDouble("x", Double.NaN).toFloat()
                        val y = json.optDouble("y", Double.NaN).toFloat()
                        if (!x.isNaN() && !y.isNaN()) listener.onTouch(action, x, y)
                    }
                }
                "status" -> connection.sendText(configJson(config))
                "clipboard_ack" -> clipboardAckListener?.invoke(json.optBoolean("ok", false))
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to parse browser text message", error)
        }
    }

    private fun readWebSocketMessage(input: InputStream): WsFrame? {
        val buffer = ByteArrayOutputStream()
        var messageOpcode = -1
        while (true) {
            val frame = readWebSocketFrame(input) ?: return null
            when (frame.opcode) {
                WS_OPCODE_CLOSE, WS_OPCODE_PING, WS_OPCODE_PONG -> return frame
                WS_OPCODE_CONTINUATION -> {
                    if (messageOpcode == -1) throw IOException("Unexpected continuation frame")
                    buffer.write(frame.payload)
                    if (frame.fin) return WsFrame(true, messageOpcode, buffer.toByteArray())
                }
                else -> {
                    messageOpcode = frame.opcode
                    buffer.reset()
                    buffer.write(frame.payload)
                    if (frame.fin) return WsFrame(true, messageOpcode, buffer.toByteArray())
                }
            }
        }
    }

    private fun readWebSocketFrame(input: InputStream): WsFrame? {
        val first = input.read()
        if (first < 0) return null
        val second = input.read()
        if (second < 0) return null
        val fin = (first and 0x80) != 0
        val opcode = first and 0x0f
        val masked = (second and 0x80) != 0
        var length = (second and 0x7f).toLong()
        if (length == 126L) {
            val bytes = readExact(input, 2) ?: return null
            length = ((bytes[0].toInt() and 0xff) shl 8 or (bytes[1].toInt() and 0xff)).toLong()
        } else if (length == 127L) {
            val bytes = readExact(input, 8) ?: return null
            var value = 0L
            for (byte in bytes) value = (value shl 8) or (byte.toLong() and 0xff)
            length = value
        }
        if (length < 0 || length > MAX_WS_PAYLOAD) throw IOException("Invalid WebSocket frame size: $length")
        val mask = if (masked) readExact(input, 4) ?: return null else null
        val payload = if (length > 0) readExact(input, length.toInt()) ?: return null else ByteArray(0)
        if (mask != null) {
            for (index in payload.indices) {
                payload[index] = (payload[index].toInt() xor mask[index % 4].toInt()).toByte()
            }
        }
        return WsFrame(fin, opcode, payload)
    }

    private fun writeHttpResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
    ) {
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value < 0) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (value == '\n'.code) break
            if (value != '\r'.code) {
                if (out.size() > MAX_HEADER_BYTES) throw IOException("HTTP header too long")
                out.write(value)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun readExact(input: InputStream, length: Int): ByteArray? {
        if (length == 0) return ByteArray(0)
        val data = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(data, offset, length - offset)
            if (read < 0) return if (offset == 0) null else throw IOException("Unexpected end of stream")
            offset += read
        }
        return data
    }

    private fun closeQuietly(socket: Socket) {
        try {
            socket.close()
        } catch (_: Exception) {
        }
    }

    private fun localIpv4Addresses(): List<String> {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            Collections.list(interfaces)
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress }
                .mapNotNull { it.hostAddress }
                .distinct()
                .toList()
        } catch (error: Exception) {
            Log.w(TAG, "Unable to list local addresses", error)
            emptyList()
        }
    }

    private data class WsFrame(val fin: Boolean, val opcode: Int, val payload: ByteArray)

    private inner class WebSocketConnection(
        private val socket: Socket,
        private val output: OutputStream,
    ) {
        private val writeLock = Any()
        @Volatile
        var closed = false
            private set

        fun sendText(text: String) {
            try {
                sendFrame(WS_OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
            } catch (error: Exception) {
                Log.w(TAG, "Unable to send web cast browser config", error)
            }
        }

        fun sendBinary(payload: ByteArray) {
            sendFrame(WS_OPCODE_BINARY, payload)
        }

        fun sendFrame(opcode: Int, payload: ByteArray) {
            synchronized(writeLock) {
                if (closed) return
                val header = ByteArrayOutputStream()
                header.write(0x80 or (opcode and 0x0f))
                when {
                    payload.size <= 125 -> header.write(payload.size)
                    payload.size <= 65535 -> {
                        header.write(126)
                        header.write((payload.size shr 8) and 0xff)
                        header.write(payload.size and 0xff)
                    }
                    else -> {
                        header.write(127)
                        val length = payload.size.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            header.write(((length shr shift) and 0xff).toInt())
                        }
                    }
                }
                output.write(header.toByteArray())
                if (payload.isNotEmpty()) output.write(payload)
                output.flush()
            }
        }

        fun close() {
            if (closed) return
            closed = true
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildHtml(address: String, port: Int, current: WebCastSenderConfig): String {
        val url = "https://$address:$port"
        return RECEIVER_PAGE
            .replace("__ADDRESS__", url)
            .replace("__AUDIO__", current.audioEnabled.toString())
            .replace("__QUALITY__", current.qualityIndex.coerceIn(0, 3).toString())
            .replace("__FPS__", current.frameRateIndex.coerceIn(0, 2).toString())
            .replace("__LIGHT__", current.lightTheme.toString())
    }

    companion object {
        @Volatile
        private var activeInstance: WebCastBrowserServer? = null
        @Volatile
        private var clipboardAckListener: ((Boolean) -> Unit)? = null

        fun hasActiveClient(): Boolean = activeInstance?.hasClient() == true

        fun sendClipboardToHost(text: String): Boolean = activeInstance?.sendClipboard(text) == true

        fun sendBridgeTextToHost(text: String): Boolean = activeInstance?.sendBridgeText(text) == true

        fun setClipboardAckListener(listener: ((Boolean) -> Unit)?) {
            clipboardAckListener = listener
        }

        private const val TAG = "WebCastBrowserServer"
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val HTTP_TIMEOUT_MS = 8_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_WS_PAYLOAD = 10 * 1024 * 1024

        private const val WS_OPCODE_CONTINUATION = 0x0
        private const val WS_OPCODE_TEXT = 0x1
        private const val WS_OPCODE_BINARY = 0x2
        private const val WS_OPCODE_CLOSE = 0x8
        private const val WS_OPCODE_PING = 0x9
        private const val WS_OPCODE_PONG = 0xA

        private val RECEIVER_PAGE = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover">
<title>Bluke 网页接收</title>
<style>
html,body{margin:0;height:100%;background:#000;color:#fff;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Microsoft YaHei",sans-serif;overflow:hidden;touch-action:none;user-select:none;-webkit-user-select:none;-webkit-touch-callout:none;-webkit-user-drag:none}
#stage{position:fixed;inset:0;display:flex;align-items:center;justify-content:center;background:#000;touch-action:none;user-select:none;-webkit-user-select:none}
#screen{position:absolute;left:0;top:0;width:0;height:0;display:block;background:#000;transform-origin:0 0;touch-action:none;user-select:none;-webkit-user-select:none;-webkit-touch-callout:none}
body.light{background:#f5f6f8;color:#0e1116}
body.light #stage{background:#f5f6f8}
body.light #screen{background:#000}
body.light #hud{background:linear-gradient(rgba(255,255,255,.97),rgba(255,255,255,.86) 70%,rgba(255,255,255,0))}
body.light .hud-btn,body.light #audioBtn{color:#0e1116;border-color:rgba(14,17,22,.45);background:rgba(255,255,255,.92)}
body.light .hud-btn.on,body.light #audioBtn.on{color:#fff;background:#0b4fbe;border-color:#0b4fbe}
body.light #centerText{color:rgba(14,17,22,.82)}
body.light #hint{color:rgba(14,17,22,.7)}
#touchStatus{opacity:.85;padding:2px 8px;border-radius:999px;background:rgba(128,128,128,.22)}
#hud{position:fixed;top:0;left:0;right:0;display:flex;flex-wrap:wrap;gap:8px;align-items:center;padding:calc(env(safe-area-inset-top,0px) + 8px) 12px 8px;background:linear-gradient(rgba(0,0,0,.72),rgba(0,0,0,0));font-size:13px;z-index:5}
#status{opacity:.92}
.dot{display:inline-block;width:8px;height:8px;border-radius:50%;background:#f5a623;margin-right:6px;vertical-align:middle}
.dot.ok{background:#36cfc9}
.dot.err{background:#ff4d4f}
#meta{opacity:.75}
.hud-btn,#audioBtn{padding:8px 13px;border-radius:999px;border:1px solid rgba(255,255,255,.55);background:rgba(17,19,24,.78);color:#fff;font-size:13px;font-weight:700;cursor:pointer;line-height:1.2;touch-action:manipulation}
.hud-btn.on,#audioBtn.on{background:#1f6feb;border-color:#9eb8ff;color:#fff}
#audioBtn{margin-left:auto}
#hint{position:fixed;left:0;right:0;bottom:calc(env(safe-area-inset-bottom,0px) + 10px);text-align:center;font-size:12px;color:rgba(255,255,255,.78);padding:0 14px;z-index:4;pointer-events:none;text-shadow:0 1px 2px rgba(0,0,0,.6)}
#center{position:fixed;inset:0;display:flex;align-items:center;justify-content:center;text-align:center;padding:24px;z-index:3;pointer-events:none}
#centerText{font-size:15px;line-height:1.7;color:rgba(255,255,255,.85);max-width:460px}
#clsPanel{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);width:min(520px,88vw);max-height:70vh;overflow:auto;background:rgba(24,24,28,.96);color:#fff;border:1px solid rgba(255,255,255,.22);border-radius:14px;padding:16px;z-index:20;display:none;user-select:text;-webkit-user-select:text;touch-action:auto;text-align:left;box-shadow:0 10px 40px rgba(0,0,0,.55)}
#clsTitle{font-weight:700;font-size:15px;margin-bottom:8px}
#clsPreview{white-space:pre-wrap;word-break:break-word;max-height:32vh;overflow:auto;font-size:13px;line-height:1.6;background:rgba(255,255,255,.08);border-radius:8px;padding:10px}
#clsActions{display:flex;gap:8px;margin-top:12px;flex-wrap:wrap}
#clsPanel button{padding:9px 14px;border-radius:10px;border:1px solid rgba(255,255,255,.35);background:#1677ff;color:#fff;font-size:13px;font-weight:700;cursor:pointer}
#clsPanel button.ghost{background:rgba(255,255,255,.12)}
#clsNote{margin-top:8px;font-size:12px;opacity:.85}
</style>
</head>
<body>
<div id="hud">
  <span class="dot" id="dot"></span><span id="status">正在连接手机…</span>
  <span id="meta"></span>
  <span id="touchStatus">安卓无障碍反向控制：检测中…</span>
  <button class="hud-btn" id="rotateBtn" onclick="rotateView()">旋转 90°</button>
  <button class="hud-btn" id="resetBtn" onclick="resetView()">重置</button>
  <button class="hud-btn" id="zoomModeBtn" onclick="toggleZoomMode()">缩放模式：关</button>
  <button id="audioBtn" onclick="enableAudio()">点按开启声音</button>
</div>
<div id="center"><div id="centerText">等待手机画面…<br>请保持本页打开，不要锁屏或切换到其他应用。</div></div>
<div id="stage"><canvas id="screen"></canvas></div>
<div id="hint">旋转、缩放只改变本页显示，不影响手机画面；缩放模式开启时不转发反向触控。退出 Bluke 后只有手机上的悬浮“恢复亮度”按钮能恢复暗屏。</div>
<div id="clsPanel">
  <div id="clsTitle">已收到手机剪贴板文本</div>
  <div id="clsPreview"></div>
  <div id="clsActions">
    <button id="clsCopy" onclick="copyClsText()">复制到主机剪贴板</button>
    <button class="ghost" onclick="hideClsPanel()">关闭</button>
  </div>
  <div id="clsNote"></div>
</div>
<script>
(function () {
  var QUALITY_NAMES = ['流畅', '标清', '高清', '原画'];
  var FPS_VALUES = [15, 30, 60];
  var canvas = document.getElementById('screen');
  var ctx = canvas.getContext('2d');
  var statusEl = document.getElementById('status');
  var dotEl = document.getElementById('dot');
  var metaEl = document.getElementById('meta');
  var touchStatusEl = document.getElementById('touchStatus');
  var audioBtn = document.getElementById('audioBtn');
  var centerEl = document.getElementById('center');
  var centerText = document.getElementById('centerText');
  var cfg = { audio: __AUDIO__, quality: __QUALITY__, fps: __FPS__, theme: __LIGHT__, touch: false };
  if (cfg.theme) document.body.classList.add('light');
  var ws = null;
  var audioCtx = null;
  var nextAudioTime = 0;
  var pendingFrame = null;
  var decoding = false;
  var lastFrameAt = 0;
  var reconnectTimer = null;
  var everConnected = false;
  var clsText = '';
  var stageEl = document.getElementById('stage');
  var rotateBtn = document.getElementById('rotateBtn');
  var resetBtn = document.getElementById('resetBtn');
  var zoomModeBtn = document.getElementById('zoomModeBtn');
  var MIN_SCALE = 1;
  var MAX_SCALE = 4;
  var zoomMode = false;
  var viewState = { rot: 0, scale: 1, panX: 0, panY: 0 };
  var contentW = 0;
  var contentH = 0;
  var baseW = 0;
  var baseH = 0;
  var viewMatrix = null;

  function normRot(r) { return ((r % 4) + 4) % 4; }
  function rotatedDims(q) { return (normRot(q) % 2 === 1) ? [contentH, contentW] : [contentW, contentH]; }
  function baseFitScale(W, H, cw, ch, q) {
    if (!(W > 0 && H > 0 && cw > 0 && ch > 0)) return 1;
    var rd = rotatedDims(q);
    var fit = Math.min(W / rd[0], H / rd[1]);
    return (isFinite(fit) && fit > 0) ? fit : 1;
  }
  function clampViewState(state, W, H, cw, ch) {
    var rot = normRot(state.rot | 0);
    var rawScale = Number(state.scale);
    var scale = isFinite(rawScale) ? Math.max(MIN_SCALE, Math.min(MAX_SCALE, rawScale)) : 1;
    var panX = isFinite(state.panX) ? state.panX : 0;
    var panY = isFinite(state.panY) ? state.panY : 0;
    if (!(W > 0 && H > 0 && cw > 0 && ch > 0)) {
      if (scale <= MIN_SCALE) { panX = 0; panY = 0; }
      return { rot: rot, scale: scale, panX: panX, panY: panY };
    }
    if (scale <= MIN_SCALE) { panX = 0; panY = 0; }
    var rd = rotatedDims(rot);
    var fit = baseFitScale(W, H, cw, ch, rot);
    var visualW = rd[0] * fit * scale;
    var visualH = rd[1] * fit * scale;
    var maxPanX = Math.max(0, (visualW - W) / 2) / W;
    var maxPanY = Math.max(0, (visualH - H) / 2) / H;
    panX = Math.max(-maxPanX, Math.min(maxPanX, panX));
    panY = Math.max(-maxPanY, Math.min(maxPanY, panY));
    return { rot: rot, scale: scale, panX: panX, panY: panY };
  }
  function buildStageMatrix(W, H, cw, ch, state) {
    var fit = baseFitScale(W, H, cw, ch, state.rot);
    var bw = cw * fit;
    var bh = ch * fit;
    var theta = normRot(state.rot) * Math.PI / 2;
    var cs = Math.cos(theta);
    var sn = Math.sin(theta);
    var k = state.scale;
    var lx = -bw / 2;
    var ly = -bh / 2;
    var sx = k * lx;
    var sy = k * ly;
    var rx = cs * sx - sn * sy;
    var ry = sn * sx + cs * sy;
    return {
      a: k * cs,
      b: k * sn,
      c: -k * sn,
      d: k * cs,
      e: W / 2 + state.panX * W + rx,
      f: H / 2 + state.panY * H + ry,
      baseW: bw,
      baseH: bh
    };
  }
  function invertMatrix(m) {
    var det = m.a * m.d - m.b * m.c;
    if (!det || !isFinite(det)) return null;
    var inv = 1 / det;
    return {
      a: m.d * inv,
      b: -m.b * inv,
      c: -m.c * inv,
      d: m.a * inv,
      e: (m.c * m.f - m.d * m.e) * inv,
      f: (m.b * m.e - m.a * m.f) * inv
    };
  }
  function applyViewTransform() {
    if (!(contentW > 0 && contentH > 0)) return;
    var W = stageEl.clientWidth || window.innerWidth;
    var H = stageEl.clientHeight || window.innerHeight;
    if (!(W > 0 && H > 0)) return;
    viewState = clampViewState(viewState, W, H, contentW, contentH);
    var m = buildStageMatrix(W, H, contentW, contentH, viewState);
    baseW = m.baseW;
    baseH = m.baseH;
    viewMatrix = m;
    canvas.style.width = baseW + 'px';
    canvas.style.height = baseH + 'px';
    canvas.style.transform = 'matrix(' + m.a + ',' + m.b + ',' + m.c + ',' + m.d + ',' + m.e + ',' + m.f + ')';
  }
  function applyGesture(factor, dx, dy) {
    if (!(contentW > 0 && contentH > 0)) return;
    var W = stageEl.clientWidth || window.innerWidth;
    var H = stageEl.clientHeight || window.innerHeight;
    if (!(W > 0 && H > 0)) return;
    var newScale = viewState.scale * (isFinite(factor) && factor > 0 ? factor : 1);
    newScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, newScale));
    viewState = clampViewState({
      rot: viewState.rot,
      scale: newScale,
      panX: viewState.panX + dx / W,
      panY: viewState.panY + dy / H
    }, W, H, contentW, contentH);
    applyViewTransform();
  }
  window.rotateView = function () {
    viewState = clampViewState({
      rot: normRot(viewState.rot + 1),
      scale: viewState.scale,
      panX: viewState.panX,
      panY: viewState.panY
    }, stageEl.clientWidth || window.innerWidth, stageEl.clientHeight || window.innerHeight, contentW, contentH);
    applyViewTransform();
  };
  window.resetView = function () {
    viewState = { rot: 0, scale: 1, panX: 0, panY: 0 };
    applyViewTransform();
  };
  function updateZoomModeBtn() {
    zoomModeBtn.textContent = '缩放模式：' + (zoomMode ? '开' : '关');
    zoomModeBtn.className = 'hud-btn' + (zoomMode ? ' on' : '');
  }
  window.toggleZoomMode = function () {
    zoomMode = !zoomMode;
    activeTouchId = null;
    mouseDown = false;
    mousePan = false;
    pointers.clear();
    lastSpan = 0;
    lastCentroid = null;
    updateZoomModeBtn();
  };

  function showClsPanel(title, text) {
    clsText = text || '';
    document.getElementById('clsTitle').textContent = title;
    document.getElementById('clsPreview').textContent = clsText;
    document.getElementById('clsNote').textContent = '';
    document.getElementById('clsPanel').style.display = 'block';
  }
  window.hideClsPanel = function () {
    document.getElementById('clsPanel').style.display = 'none';
  };
  function sendClipboardAck(ok) {
    if (ws && ws.readyState === 1) ws.send(JSON.stringify({ type: 'clipboard_ack', ok: !!ok }));
  }
  function writeHostClipboard() {
    if (!navigator.clipboard || !navigator.clipboard.writeText) return Promise.reject(new Error('unsupported'));
    return navigator.clipboard.writeText(clsText);
  }
  function noteCopy(text) {
    document.getElementById('clsNote').textContent = text;
  }
  window.copyClsText = function () {
    writeHostClipboard().then(function () {
      noteCopy('已复制到主机剪贴板');
      sendClipboardAck(true);
    }, function () {
      noteCopy('复制失败：浏览器需要用户手势，请再次点按“复制到主机剪贴板”。');
    });
  };
  function handlePhoneText(title, text) {
    showClsPanel(title, text);
    writeHostClipboard().then(function () {
      noteCopy('已自动复制到主机剪贴板');
      sendClipboardAck(true);
    }, function () {
      noteCopy('请点按“复制到主机剪贴板”完成复制。');
    });
  }

  function setStatus(text, kind) {
    statusEl.textContent = text;
    dotEl.className = 'dot' + (kind ? ' ' + kind : '');
  }
  function updateMeta() {
    var q = QUALITY_NAMES[Math.max(0, Math.min(3, cfg.quality | 0))] || '标清';
    var fps = FPS_VALUES[Math.max(0, Math.min(2, cfg.fps | 0))] || 30;
    metaEl.textContent = '画质 ' + q + ' · ' + fps + ' fps';
  }
  function showCenter(text) {
    if (text) {
      centerText.innerHTML = text;
      centerEl.style.display = 'flex';
    } else {
      centerEl.style.display = 'none';
    }
  }
  function updateAudioBtn() {
    if (!cfg.audio) {
      audioBtn.style.display = 'none';
      return;
    }
    audioBtn.style.display = '';
    var on = audioCtx && audioCtx.state === 'running';
    audioBtn.textContent = on ? '声音已开启' : '点按开启声音';
    audioBtn.className = on ? 'on' : '';
  }
  function ensureAudioContext() {
    if (audioCtx) return audioCtx;
    var Ctor = window.AudioContext || window.webkitAudioContext;
    if (!Ctor) return null;
    try { audioCtx = new Ctor({ sampleRate: 48000 }); }
    catch (e) { try { audioCtx = new Ctor(); } catch (e2) { audioCtx = null; } }
    nextAudioTime = 0;
    return audioCtx;
  }
  function enableAudio() {
    var c = ensureAudioContext();
    if (!c) {
      audioBtn.textContent = '此浏览器不支持网页声音';
      return;
    }
    try {
      var silent = c.createBuffer(1, 1, 22050);
      var src = c.createBufferSource();
      src.buffer = silent;
      src.connect(c.destination);
      src.start(0);
    } catch (e) { }
    if (c.resume) {
      c.resume().then(updateAudioBtn, updateAudioBtn);
    } else {
      updateAudioBtn();
    }
  }
  window.enableAudio = enableAudio;

  function connect() {
    if (ws && (ws.readyState === 0 || ws.readyState === 1)) return;
    var socket = new WebSocket('wss://' + location.host + '/ws');
    socket.binaryType = 'arraybuffer';
    ws = socket;
    socket.onopen = function () {
      if (ws !== socket) return;
      everConnected = true;
      setStatus('已连接手机，等待画面…', '');
      socket.send(JSON.stringify({ type: 'status' }));
    };
    socket.onclose = function () {
      if (ws !== socket) return;
      ws = null;
      window.resetView();
      setStatus('连接已断开，正在重连…', 'err');
      if (reconnectTimer) clearTimeout(reconnectTimer);
      reconnectTimer = setTimeout(connect, 1500);
    };
    socket.onerror = function () { };
    socket.onmessage = function (event) {
      if (ws !== socket) return;
      if (typeof event.data === 'string') {
        try {
          var msg = JSON.parse(event.data);
          if (msg && msg.type === 'config') {
            if (typeof msg.audio === 'boolean') cfg.audio = msg.audio;
            if (typeof msg.quality === 'number') cfg.quality = msg.quality;
            if (typeof msg.fps === 'number') cfg.fps = msg.fps;
            if (typeof msg.touch === 'boolean') {
              cfg.touch = msg.touch;
              touchStatusEl.textContent = '安卓无障碍反向控制：' + (msg.touch ? '已开启' : '未开启');
            }
            if (typeof msg.theme === 'boolean') document.body.classList.toggle('light', msg.theme);
            updateMeta();
            updateAudioBtn();
          } else if (msg && msg.type === 'clipboard') {
            handlePhoneText('已收到手机剪贴板文本', msg.text || '');
          } else if (msg && msg.type === 'bridge_text') {
            handlePhoneText('已收到手机文本', msg.text || '');
          }
        } catch (e) { }
        return;
      }
      handleBinary(event.data);
    };
  }

  function handleBinary(data) {
    if (!(data instanceof ArrayBuffer) || data.byteLength < 5) return;
    var dv = new DataView(data);
    var type = dv.getUint8(4);
    if (type === 1) {
      if (data.byteLength < 21) return;
      var len = dv.getUint32(17, false);
      if (len < 1 || data.byteLength < 21 + len) return;
      queueFrame(new Uint8Array(data, 21, len));
    } else if (type === 2) {
      if (data.byteLength < 29) return;
      var sampleRate = dv.getUint32(5, false);
      var channels = dv.getUint32(9, false);
      var bitDepth = dv.getUint32(13, false);
      var audioLen = dv.getUint32(25, false);
      if (bitDepth !== 16 || sampleRate < 8000 || channels < 1 || channels > 8) return;
      if (audioLen < 2 || data.byteLength < 29 + audioLen) return;
      playPcm(new Uint8Array(data, 29, audioLen), sampleRate, channels);
    }
  }

  function queueFrame(bytes) {
    pendingFrame = bytes;
    if (!decoding) decodeNext();
  }
  function decodeNext() {
    if (!pendingFrame) { decoding = false; return; }
    var bytes = pendingFrame;
    pendingFrame = null;
    decoding = true;
    var blob = new Blob([bytes], { type: 'image/jpeg' });
    if (window.createImageBitmap) {
      createImageBitmap(blob).then(function (bmp) {
        drawBitmap(bmp);
        finishDecode();
      }, function () { finishDecode(); });
    } else {
      var url = URL.createObjectURL(blob);
      var img = new Image();
      img.onload = function () {
        drawBitmap(img);
        URL.revokeObjectURL(url);
        finishDecode();
      };
      img.onerror = function () {
        URL.revokeObjectURL(url);
        finishDecode();
      };
      img.src = url;
    }
  }
  function finishDecode() {
    decoding = false;
    if (pendingFrame) decodeNext();
  }
  function drawBitmap(source) {
    var w = source.width;
    var h = source.height;
    if (!w || !h) return;
    if (canvas.width !== w) canvas.width = w;
    if (canvas.height !== h) canvas.height = h;
    contentW = w;
    contentH = h;
    ctx.drawImage(source, 0, 0, w, h);
    applyViewTransform();
    if (source.close) { try { source.close(); } catch (e) { } }
    var now = Date.now();
    if (now - lastFrameAt > 900) setStatus('投屏中', 'ok');
    lastFrameAt = now;
    if (centerEl.style.display !== 'none') showCenter('');
  }

  function playPcm(bytes, sampleRate, channels) {
    if (!cfg.audio || !audioCtx || audioCtx.state !== 'running') return;
    var sampleCount = bytes.length >> 1;
    var frames = Math.floor(sampleCount / channels);
    if (frames < 1) return;
    var view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    var pcm = new Float32Array(frames);
    for (var i = 0; i < frames; i++) {
      var sum = 0;
      for (var ch = 0; ch < channels; ch++) {
        sum += view.getInt16((i * channels + ch) * 2, true) / 32768;
      }
      pcm[i] = sum / channels;
    }
    var buffer;
    try { buffer = audioCtx.createBuffer(1, frames, sampleRate); }
    catch (e) { return; }
    if (buffer.copyToChannel) buffer.copyToChannel(pcm, 0);
    else buffer.getChannelData(0).set(pcm);
    var node = audioCtx.createBufferSource();
    node.buffer = buffer;
    node.connect(audioCtx.destination);
    var now = audioCtx.currentTime;
    if (nextAudioTime < now + 0.03 || nextAudioTime > now + 0.7) nextAudioTime = now + 0.06;
    try { node.start(nextAudioTime); } catch (e) { return; }
    nextAudioTime += frames / sampleRate;
    node.onended = function () { try { node.disconnect(); } catch (e) { } };
  }

  function clientToContent(clientX, clientY) {
    if (!viewMatrix || !(baseW > 0 && baseH > 0)) return null;
    var inv = invertMatrix(viewMatrix);
    if (!inv) return null;
    var rect = stageEl.getBoundingClientRect();
    var sx = clientX - rect.left;
    var sy = clientY - rect.top;
    var lx = inv.a * sx + inv.c * sy + inv.e;
    var ly = inv.b * sx + inv.d * sy + inv.f;
    return { x: lx / baseW, y: ly / baseH };
  }
  function sendTouch(action, clientX, clientY) {
    if (!(ws && ws.readyState === 1)) return;
    var p = clientToContent(clientX, clientY);
    if (!p) return;
    var x = p.x;
    var y = p.y;
    if (action === 'up') {
      x = Math.max(0, Math.min(1, x));
      y = Math.max(0, Math.min(1, y));
    } else if (x < 0 || x > 1 || y < 0 || y > 1) {
      return;
    }
    ws.send(JSON.stringify({ type: 'touch', action: action, x: Math.round(x * 10000) / 10000, y: Math.round(y * 10000) / 10000 }));
  }
  var activeTouchId = null;
  var mouseDown = false;
  var mousePan = false;
  var lastMouseX = 0;
  var lastMouseY = 0;
  var pointers = new Map();
  var lastSpan = 0;
  var lastCentroid = null;

  function pointerCentroidAndSpan() {
    var pts = [];
    pointers.forEach(function (p) { pts.push(p); });
    if (pts.length === 1) {
      return { centroid: pts[0], span: 0 };
    }
    var a = pts[0];
    var b = pts[1];
    return {
      centroid: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 },
      span: Math.hypot(b.x - a.x, b.y - a.y)
    };
  }
  function syncPointerGesture(forceStart) {
    var info = pointerCentroidAndSpan();
    if (!info.centroid) {
      lastSpan = 0;
      lastCentroid = null;
      return;
    }
    if (forceStart || !lastCentroid || (info.span > 0 && lastSpan <= 0)) {
      lastCentroid = info.centroid;
      lastSpan = info.span;
      return;
    }
    var dx = info.centroid.x - lastCentroid.x;
    var dy = info.centroid.y - lastCentroid.y;
    var factor = (info.span > 0 && lastSpan > 0) ? (info.span / lastSpan) : 1;
    if (dx !== 0 || dy !== 0 || factor !== 1) {
      applyGesture(factor, dx, dy);
    }
    lastCentroid = info.centroid;
    lastSpan = info.span;
  }

  canvas.addEventListener('touchstart', function (e) {
    if (zoomMode) {
      e.preventDefault();
      for (var i = 0; i < e.changedTouches.length; i++) {
        var ct = e.changedTouches[i];
        pointers.set(ct.identifier, { x: ct.clientX, y: ct.clientY });
      }
      syncPointerGesture(true);
      return;
    }
    e.preventDefault();
    var t = e.changedTouches[0];
    if (!t || activeTouchId !== null) return;
    activeTouchId = t.identifier;
    sendTouch('down', t.clientX, t.clientY);
  }, { passive: false });
  canvas.addEventListener('touchmove', function (e) {
    e.preventDefault();
    if (zoomMode) {
      for (var i = 0; i < e.changedTouches.length; i++) {
        var ct = e.changedTouches[i];
        if (pointers.has(ct.identifier)) {
          pointers.set(ct.identifier, { x: ct.clientX, y: ct.clientY });
        }
      }
      syncPointerGesture(false);
      return;
    }
    for (var j = 0; j < e.changedTouches.length; j++) {
      var t = e.changedTouches[j];
      if (t.identifier === activeTouchId) sendTouch('move', t.clientX, t.clientY);
    }
  }, { passive: false });
  function endTouch(e) {
    e.preventDefault();
    if (zoomMode) {
      for (var i = 0; i < e.changedTouches.length; i++) {
        pointers.delete(e.changedTouches[i].identifier);
      }
      syncPointerGesture(true);
      return;
    }
    for (var j = 0; j < e.changedTouches.length; j++) {
      var t = e.changedTouches[j];
      if (t.identifier === activeTouchId) {
        activeTouchId = null;
        sendTouch('up', t.clientX, t.clientY);
      }
    }
  }
  canvas.addEventListener('touchend', endTouch, { passive: false });
  canvas.addEventListener('touchcancel', endTouch, { passive: false });
  document.addEventListener('touchmove', function (e) {
    if (e.target && e.target.closest && e.target.closest('#clsPanel')) return;
    e.preventDefault();
  }, { passive: false });
  document.addEventListener('gesturestart', function (e) { e.preventDefault(); });
  canvas.addEventListener('mousedown', function (e) {
    if (zoomMode) {
      e.preventDefault();
      mousePan = true;
      lastMouseX = e.clientX;
      lastMouseY = e.clientY;
      return;
    }
    if (activeTouchId !== null) return;
    mouseDown = true;
    sendTouch('down', e.clientX, e.clientY);
  });
  window.addEventListener('mousemove', function (e) {
    if (zoomMode) {
      if (!mousePan) return;
      var dx = e.clientX - lastMouseX;
      var dy = e.clientY - lastMouseY;
      lastMouseX = e.clientX;
      lastMouseY = e.clientY;
      applyGesture(1, dx, dy);
      return;
    }
    if (!mouseDown) return;
    sendTouch('move', e.clientX, e.clientY);
  });
  window.addEventListener('mouseup', function (e) {
    if (zoomMode) {
      mousePan = false;
      return;
    }
    if (!mouseDown) return;
    mouseDown = false;
    sendTouch('up', e.clientX, e.clientY);
  });
  canvas.addEventListener('wheel', function (e) {
    if (!zoomMode) return;
    e.preventDefault();
    applyGesture(e.deltaY < 0 ? 1.12 : (1 / 1.12), 0, 0);
  }, { passive: false });
  window.addEventListener('resize', function () { applyViewTransform(); });
  updateZoomModeBtn();

  updateMeta();
  updateAudioBtn();
  setInterval(function () {
    if (ws && ws.readyState === 1) ws.send(JSON.stringify({ type: 'status' }));
  }, 2000);
  setInterval(function () {
    if (lastFrameAt && Date.now() - lastFrameAt > 2500 && everConnected) {
      setStatus('等待画面…', '');
    }
  }, 1000);
  connect();
})();
</script>
</body>
</html>
"""
    }
}
