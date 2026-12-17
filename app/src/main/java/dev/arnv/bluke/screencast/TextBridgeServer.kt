package dev.arnv.bluke.screencast

import android.content.Context
import android.util.Base64
import android.util.Log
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
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

/**
 * Lightweight LAN text bridge.
 *
 * It serves one HTTPS page with a single WebSocket text channel on [DEFAULT_PORT]. The page
 * receives text pushed from the phone, caches it and tries to write it to the host clipboard.
 * It needs no MediaProjection, no video casting and does not touch the PC cast port 7890.
 */
object TextBridgeServer {
    const val DEFAULT_PORT = 8093

    private const val TAG = "TextBridgeServer"
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private const val HTTP_TIMEOUT_MS = 8_000
    private const val MAX_HEADER_BYTES = 16 * 1024
    private const val MAX_WS_PAYLOAD = 4 * 1024 * 1024
    private const val WS_OPCODE_CONTINUATION = 0x0
    private const val WS_OPCODE_TEXT = 0x1
    private const val WS_OPCODE_BINARY = 0x2
    private const val WS_OPCODE_CLOSE = 0x8
    private const val WS_OPCODE_PING = 0x9
    private const val WS_OPCODE_PONG = 0xA

    private val lock = Any()
    @Volatile private var running = false
    private var serverSocket: SSLServerSocket? = null
    private var acceptThread: Thread? = null
    private val connections = Collections.synchronizedSet(mutableSetOf<Socket>())
    @Volatile private var clientConnection: ClientConnection? = null
    @Volatile private var lastText: String = ""

    fun start(@Suppress("UNUSED_PARAMETER") context: Context): Boolean {
        synchronized(lock) {
            if (running) return true
            running = true
            val thread = Thread({ runServer() }, "BlukeTextBridgeServer")
            acceptThread = thread
            thread.start()
            return true
        }
    }

    fun stop() {
        val thread: Thread?
        synchronized(lock) {
            if (!running) return
            running = false
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            serverSocket = null
            thread = acceptThread
            acceptThread = null
        }
        synchronized(connections) {
            connections.toList().forEach { socket ->
                try {
                    socket.close()
                } catch (_: Exception) {
                }
            }
            connections.clear()
        }
        clientConnection?.close()
        clientConnection = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(500)
            } catch (_: InterruptedException) {
            }
        }
    }

    fun isRunning(): Boolean = running

    fun hasClient(): Boolean = clientConnection?.closed == false

    /** The page URL to open on the host browser, or null when the server is not running. */
    fun address(): String? {
        if (!running) return null
        val ip = localIpv4Addresses().firstOrNull() ?: "127.0.0.1"
        return "https://$ip:$DEFAULT_PORT"
    }

    fun sendClipboardToHost(text: String): Boolean = sendText(text)

    fun sendBridgeTextToHost(text: String): Boolean = sendText(text)

    fun sendText(text: String): Boolean {
        val connection = clientConnection ?: return false
        if (connection.closed) return false
        lastText = text
        return try {
            connection.sendText(
                JSONObject()
                    .put("type", "clipboard")
                    .put("text", text)
                    .toString()
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun runServer() {
        var server: SSLServerSocket? = null
        try {
            val sslContext = createSslContext()
            server = sslContext.serverSocketFactory.createServerSocket() as SSLServerSocket
            server.reuseAddress = true
            server.bind(InetSocketAddress(DEFAULT_PORT))
            synchronized(lock) {
                if (!running) {
                    try {
                        server.close()
                    } catch (_: Exception) {
                    }
                    return
                }
                serverSocket = server
            }
            while (running) {
                val socket = try {
                    server.accept()
                } catch (error: Exception) {
                    if (running) Log.w(TAG, "Text bridge accept failed", error)
                    break
                }
                if (!running) {
                    closeQuietly(socket)
                    break
                }
                connections.add(socket)
                Thread({ handleConnection(socket) }, "BlukeTextBridgeConn").start()
            }
        } catch (_: BindException) {
            Log.e(TAG, "Text bridge port $DEFAULT_PORT is already in use")
        } catch (error: Exception) {
            if (running) Log.e(TAG, "Text bridge server failed", error)
        } finally {
            try {
                server?.close()
            } catch (_: Exception) {
            }
            synchronized(lock) {
                if (serverSocket === server) serverSocket = null
                running = false
                acceptThread = null
            }
            synchronized(connections) {
                connections.toList().forEach { socket ->
                    try {
                        socket.close()
                    } catch (_: Exception) {
                    }
                }
                connections.clear()
            }
            clientConnection?.close()
            clientConnection = null
        }
    }

    private fun createSslContext(): SSLContext {
        val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
        keyPairGenerator.initialize(2048, SecureRandom())
        val keyPair = keyPairGenerator.generateKeyPair()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 24L * 60 * 60 * 1000)
        val notAfter = Date(now + 3650L * 24 * 60 * 60 * 1000)
        val subject = X500Name("CN=Bluke Text Bridge, O=Bluke")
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
        val password = "bluke-text-bridge".toCharArray()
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
                writeHttpResponse(output, 200, "OK", "text/html; charset=utf-8", PAGE.toByteArray(Charsets.UTF_8))
            } else if (path == "/favicon.ico") {
                writeHttpResponse(output, 204, "No Content", "image/x-icon", ByteArray(0))
            } else {
                writeHttpResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not found".toByteArray())
            }
        } catch (error: Exception) {
            if (running) Log.w(TAG, "Text bridge HTTP connection failed", error)
        } finally {
            connections.remove(socket)
            closeQuietly(socket)
        }
    }

    private fun handleWebSocket(socket: Socket, input: InputStream, output: OutputStream) {
        val connection = ClientConnection(socket, output)
        val previous = clientConnection
        clientConnection = connection
        if (previous != null && previous !== connection) previous.close()
        // Replay the latest text so a page refresh still has it cached.
        val cached = lastText
        if (cached.isNotEmpty()) {
            try {
                connection.sendText(JSONObject().put("type", "clipboard").put("text", cached).toString())
            } catch (_: Exception) {
            }
        }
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
                    WS_OPCODE_PONG, WS_OPCODE_BINARY, WS_OPCODE_TEXT -> Unit
                }
            }
        } catch (error: Exception) {
            if (running) Log.w(TAG, "Text bridge WebSocket ended", error)
        } finally {
            if (clientConnection === connection) clientConnection = null
            connection.close()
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

    private class ClientConnection(
        private val socket: Socket,
        private val output: OutputStream,
    ) {
        private val writeLock = Any()
        @Volatile
        var closed = false
            private set

        fun sendText(text: String) {
            sendFrame(WS_OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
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

    private val PAGE = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Bluke 文本桥</title>
<style>
html,body{margin:0;padding:0;background:#111;color:#fff;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Microsoft YaHei",sans-serif}
main{max-width:640px;margin:0 auto;padding:20px 16px 32px}
h1{font-size:18px;margin:0 0 8px}
#status{font-size:13px;opacity:.8;margin-bottom:14px}
#text{white-space:pre-wrap;word-break:break-word;min-height:120px;max-height:55vh;overflow:auto;background:#1e1e24;border:1px solid #33333d;border-radius:12px;padding:12px;font-size:15px;line-height:1.6}
button{margin-top:14px;padding:12px 18px;border-radius:12px;border:1px solid #4a8cff;background:#1677ff;color:#fff;font-size:15px;font-weight:700;cursor:pointer}
#note{margin-top:10px;font-size:13px;opacity:.85;line-height:1.5}
</style>
</head>
<body>
<main>
<h1>Bluke 文本桥（剪贴板 / 中文输入）</h1>
<div id="status">正在连接手机…</div>
<div id="text"></div>
<button id="copy" onclick="copyText()">复制文本</button>
<div id="note">收到手机文本后会自动尝试写入主机剪贴板；如果 Safari 没有自动写入，请点按上方“复制文本”，再切回目标应用粘贴。</div>
</main>
<script>
(function () {
  var ws = null;
  var last = '';
  var statusEl = document.getElementById('status');
  var textEl = document.getElementById('text');
  var noteEl = document.getElementById('note');
  try { last = localStorage.getItem('bluke_text_bridge') || ''; } catch (e) {}
  function render() { textEl.textContent = last; }
  function tryCopy(auto) {
    if (!last) return;
    if (!navigator.clipboard || !navigator.clipboard.writeText) {
      noteEl.textContent = '请长按上方文本复制，或点按“复制文本”。';
      return;
    }
    navigator.clipboard.writeText(last).then(function () {
      noteEl.textContent = '已写入主机剪贴板。切回目标应用后粘贴即可。';
    }, function () {
      noteEl.textContent = '浏览器未允许自动写入剪贴板，请点按“复制文本”后再粘贴。';
    });
  }
  window.copyText = function () { tryCopy(false); };
  function connect() {
    if (ws && (ws.readyState === 0 || ws.readyState === 1)) return;
    var socket = new WebSocket('wss://' + location.host + '/ws');
    ws = socket;
    socket.onopen = function () {
      if (ws !== socket) return;
      statusEl.textContent = '已连接手机';
    };
    socket.onclose = function () {
      if (ws !== socket) return;
      ws = null;
      statusEl.textContent = '连接已断开，正在重连…';
      setTimeout(connect, 1500);
    };
    socket.onerror = function () {};
    socket.onmessage = function (event) {
      if (ws !== socket) return;
      try {
        var msg = JSON.parse(event.data);
        if (msg && (msg.type === 'clipboard' || msg.type === 'bridge_text')) {
          last = msg.text || '';
          render();
          try { localStorage.setItem('bluke_text_bridge', last); } catch (e) {}
          tryCopy(true);
        }
      } catch (e) {}
    };
  }
  render();
  connect();
})();
</script>
</body>
</html>
""".trimIndent()
}
