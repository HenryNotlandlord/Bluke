package dev.arnv.bluke.screencast

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Base64
import android.util.Log
import dev.arnv.bluke.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class WebCastConfig(
    val audioEnabled: Boolean = false,
    val qualityIndex: Int = 1,
    val frameRateIndex: Int = 1,
    val portrait: Boolean = true,
)

data class WebCastFrame(val bitmap: Bitmap, val id: Long)

/** Latest decoded browser frame, shared by the preview page and the floating window. */
object WebCastFrameBus {
    private val counter = AtomicLong(0)
    private val mutableFrame = MutableStateFlow<WebCastFrame?>(null)
    val frame = mutableFrame.asStateFlow()

    fun publish(bitmap: Bitmap) {
        mutableFrame.value = WebCastFrame(bitmap, counter.incrementAndGet())
    }

    fun clear() {
        mutableFrame.value = null
    }
}

/**
 * Small HTTPS + WebSocket server for browser screen casting.
 * Serves the control page on every HTTPS GET and accepts browser frames on /ws.
 */
class WebCastServer(
    private val context: Context,
    private val port: Int,
    initialConfig: WebCastConfig,
    private val listener: Listener,
) {
    interface Listener {
        fun onListening()
        fun onClientConnected(connected: Boolean)
        fun onCastingChanged(casting: Boolean)
        fun onError(message: String)
    }

    @Volatile
    private var config: WebCastConfig = initialConfig

    @Volatile
    private var running = false
    private var serverSocket: SSLServerSocket? = null
    private var acceptThread: Thread? = null
    private val connections = Collections.synchronizedSet(mutableSetOf<Socket>())
    @Volatile
    private var clientConnection: WebSocketConnection? = null
    private val casting = AtomicBoolean(false)
    private val audioPlayer = WebAudioPlayer()

    fun start() {
        if (running) return
        running = true
        acceptThread = Thread({ runServer() }, "BlukeWebCastServer").apply { start() }
    }

    fun updateConfig(newConfig: WebCastConfig) {
        config = newConfig
        audioPlayer.setPlaybackEnabled(newConfig.audioEnabled)
        val connection = clientConnection
        if (connection != null) {
            connection.sendText(configJson(newConfig))
        }
    }

    fun stop() {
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
        audioPlayer.setPlaybackEnabled(false)
        audioPlayer.stop()
        resetCasting()
        listener.onClientConnected(false)
        listener.onCastingChanged(false)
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
                    if (running) Log.w(TAG, "Web cast accept failed", error)
                    break
                }
                if (!running) {
                    closeQuietly(socket)
                    break
                }
                connections.add(socket)
                Thread({ handleConnection(socket) }, "BlukeWebConn").start()
            }
        } catch (_: BindException) {
            Log.e(TAG, "Web cast port $port is already in use")
            if (running) listener.onError(context.getString(R.string.screen_cast_web_port_unavailable, port))
        } catch (error: Exception) {
            if (running) {
                Log.e(TAG, "Web cast server failed", error)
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
            audioPlayer.setPlaybackEnabled(false)
            audioPlayer.stop()
            resetCasting()
            if (wasRunning) {
                listener.onClientConnected(false)
                listener.onCastingChanged(false)
            }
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
            if (running) Log.w(TAG, "Web cast HTTP connection failed", error)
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
        audioPlayer.start()
        audioPlayer.setPlaybackEnabled(config.audioEnabled)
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
                    WS_OPCODE_PONG -> Unit
                    WS_OPCODE_TEXT -> handleTextMessage(frame.payload)
                    WS_OPCODE_BINARY -> handleBinaryMessage(frame.payload)
                }
            }
        } catch (error: Exception) {
            if (running) Log.w(TAG, "Web cast WebSocket ended", error)
        } finally {
            if (clientConnection === connection) {
                clientConnection = null
                audioPlayer.setPlaybackEnabled(false)
                resetCasting()
                listener.onClientConnected(false)
                listener.onCastingChanged(false)
            }
            connection.close()
        }
    }

    private fun handleTextMessage(payload: ByteArray) {
        val text = payload.toString(Charsets.UTF_8)
        if (text.contains("\"stop\"")) {
            resetCasting()
            listener.onCastingChanged(false)
        }
    }

    private fun handleBinaryMessage(payload: ByteArray) {
        when (val message = WebCastProtocol.parse(payload)) {
            is WebCastProtocol.VideoFrame -> {
                val bitmap = decodeFrame(message.data) ?: return
                if (casting.compareAndSet(false, true)) {
                    listener.onCastingChanged(true)
                }
                WebCastFrameBus.publish(bitmap)
            }
            is WebCastProtocol.AudioFrame -> {
                if (!config.audioEnabled) return
                audioPlayer.offer(ScreenCastAudioFrame(message.format, message.timestampUs, message.data))
            }
            null -> Unit
        }
    }

    private fun decodeFrame(data: ByteArray): Bitmap? {
        if (data.isEmpty()) return null
        return try {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(data, 0, data.size, options)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to decode web cast frame", error)
            null
        }
    }

    private fun resetCasting() {
        casting.set(false)
        WebCastFrameBus.clear()
        audioPlayer.clearQueue()
    }

    private fun configJson(value: WebCastConfig): String =
        "{\"type\":\"config\",\"audio\":${value.audioEnabled},\"quality\":${value.qualityIndex}," +
            "\"fps\":${value.frameRateIndex},\"portrait\":${value.portrait}}"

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
                Log.w(TAG, "Unable to send web cast config", error)
            }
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

    private inner class WebAudioPlayer {
        private val queue = ArrayBlockingQueue<ScreenCastAudioFrame>(AUDIO_QUEUE_CAPACITY)
        @Volatile
        private var active = false
        @Volatile
        private var playbackEnabled = false
        private var thread: Thread? = null
        private var track: AudioTrack? = null
        private var trackFormat: ScreenCastAudioFormat? = null

        fun start() {
            if (active) return
            active = true
            thread = Thread({ loop() }, "BlukeWebCastAudio").apply { start() }
        }

        fun setPlaybackEnabled(enabled: Boolean) {
            playbackEnabled = enabled
            if (!enabled) queue.clear()
        }

        fun clearQueue() {
            queue.clear()
        }

        fun offer(frame: ScreenCastAudioFrame) {
            if (queue.remainingCapacity() == 0) queue.poll()
            queue.offer(frame)
        }

        fun stop() {
            active = false
            playbackEnabled = false
            queue.clear()
            val worker = thread
            thread = null
            if (worker != null && worker !== Thread.currentThread()) {
                try {
                    worker.interrupt()
                    worker.join(500)
                } catch (_: InterruptedException) {
                }
            }
            releaseTrack()
        }

        private fun loop() {
            try {
                while (active) {
                    if (!playbackEnabled) {
                        releaseTrack()
                        queue.clear()
                        try {
                            Thread.sleep(30)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }
                    val frame = try {
                        queue.poll(80, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (frame == null) {
                        if (!playbackEnabled) {
                            releaseTrack()
                            queue.clear()
                        }
                        continue
                    }
                    if (!playbackEnabled) {
                        queue.clear()
                        releaseTrack()
                        continue
                    }
                    if (frame.data.isEmpty()) continue
                    val audioTrack = ensureTrack(frame.format) ?: continue
                    try {
                        if (audioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) audioTrack.play()
                        var offset = 0
                        while (offset < frame.data.size && active && playbackEnabled) {
                            val written = audioTrack.write(
                                frame.data,
                                offset,
                                frame.data.size - offset,
                                AudioTrack.WRITE_BLOCKING,
                            )
                            if (written <= 0) break
                            offset += written
                        }
                    } catch (error: Exception) {
                        Log.w(TAG, "Web cast audio playback failed", error)
                        releaseTrack()
                    }
                }
            } finally {
                releaseTrack()
                queue.clear()
            }
        }

        private fun ensureTrack(format: ScreenCastAudioFormat): AudioTrack? {
            val existing = track
            if (existing != null && trackFormat == format) return existing
            releaseTrack()
            if (format.bitDepth != 16) return null
            val channelMask = if (format.channelCount >= 2) {
                AudioFormat.CHANNEL_OUT_STEREO
            } else {
                AudioFormat.CHANNEL_OUT_MONO
            }
            val minBuffer = AudioTrack.getMinBufferSize(
                format.sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) return null
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(format.sampleRate)
                        .setChannelMask(channelMask)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuffer * 2, 8_192))
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            val created = try {
                builder.build()
            } catch (error: Exception) {
                Log.w(TAG, "Unable to build web cast AudioTrack", error)
                return null
            }
            if (created.state != AudioTrack.STATE_INITIALIZED) {
                try {
                    created.release()
                } catch (_: Exception) {
                }
                return null
            }
            track = created
            trackFormat = format
            return created
        }

        private fun releaseTrack() {
            val current = track
            track = null
            trackFormat = null
            if (current != null) {
                try {
                    if (current.playState == AudioTrack.PLAYSTATE_PLAYING) current.stop()
                } catch (_: Exception) {
                }
                try {
                    current.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun buildHtml(address: String, port: Int, current: WebCastConfig): String {
        val url = "https://$address:$port"
        return HTML_PAGE
            .replace("__ADDRESS__", url)
            .replace("__AUDIO__", current.audioEnabled.toString())
            .replace("__QUALITY__", current.qualityIndex.coerceIn(0, 3).toString())
            .replace("__FPS__", current.frameRateIndex.coerceIn(0, 2).toString())
            .replace("__PORTRAIT__", current.portrait.toString())
    }

    companion object {
        private const val TAG = "WebCastServer"
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val HTTP_TIMEOUT_MS = 8_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_WS_PAYLOAD = 10 * 1024 * 1024
        private const val AUDIO_QUEUE_CAPACITY = 12

        private const val WS_OPCODE_CONTINUATION = 0x0
        private const val WS_OPCODE_TEXT = 0x1
        private const val WS_OPCODE_BINARY = 0x2
        private const val WS_OPCODE_CLOSE = 0x8
        private const val WS_OPCODE_PING = 0x9
        private const val WS_OPCODE_PONG = 0xA

        private val HTML_PAGE = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Bluke 网页投屏</title>
<style>
body{margin:0;padding:16px;background:#f3f5f8;color:#1f2329;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","Microsoft YaHei",sans-serif}
.wrap{max-width:720px;margin:0 auto}
.warning{background:#fff1f0;border:1px solid #ff7875;border-radius:12px;padding:14px 16px;color:#a8071a;line-height:1.65;margin-bottom:14px}
.warning h2{margin:0 0 6px;font-size:17px;color:#cf1322}
.warning p{margin:0;font-size:14px}
.card{background:#fff;border-radius:12px;padding:16px;margin-bottom:14px;box-shadow:0 2px 10px rgba(0,0,0,.06)}
.card h2{margin:0 0 10px;font-size:16px}
.address{background:#f0f3f8;border:1px dashed #9aa7bd;border-radius:10px;padding:12px;font-size:17px;font-weight:600;color:#1d39c4;word-break:break-all;cursor:pointer;user-select:all}
.hint{font-size:12px;color:#7a8494;margin-top:6px}
.status{margin:12px 0;font-size:14px;color:#8c8c8c}
.status.ok{color:#237804;font-weight:600}
.status.error{color:#cf1322;font-weight:600}
.btn{display:block;width:100%;padding:13px;border:0;border-radius:10px;background:#1677ff;color:#fff;font-size:16px;font-weight:600;cursor:pointer}
.btn.stop{background:#d9363e}
.note{font-size:13px;color:#ad6800;min-height:18px;margin-top:10px}
ol{margin:0;padding-left:22px;line-height:1.8;font-size:14px}
li{margin-bottom:4px}
</style>
</head>
<body>
<div class="wrap">
  <div class="warning">
    <h2>重要提示</h2>
    <p>投屏成功后请勿隐藏或关闭电脑上的浏览器，否则会暂停或断开投屏。正确做法是：长按浏览器窗口顶部标题栏，把窗口拖到电脑屏幕最底部，再去操作其他软件。部分软件仍会阻断浏览器投屏时，请改用「电脑投屏」方式。</p>
  </div>
  <div class="card">
    <h2>服务地址（在电脑浏览器打开，或轻触复制）</h2>
    <div id="address" class="address" onclick="copyAddress()">__ADDRESS__</div>
    <div class="hint">请让手机和电脑连接到同一个局域网。</div>
    <div id="status" class="status">未连接</div>
    <button id="toggle" class="btn" onclick="onToggleClick()">开始投屏服务</button>
    <div id="note" class="note"></div>
  </div>
  <div class="card">
    <h2>快速上手</h2>
    <ol>
      <li>保持本页面打开，不要退出。</li>
      <li>在电脑 Chrome 或 Edge 浏览器中打开上面的服务地址。</li>
      <li>若提示“连接不是私密连接”，点击“高级”，再点击“继续前往”。</li>
      <li>在电脑投屏页点击“开始投屏服务”。</li>
      <li>系统弹窗选择“整个屏幕”或“窗口”，然后点击“分享”。要投声音请勾选“分享系统音频”。</li>
      <li>投屏成功后手机实时显示电脑画面。</li>
    </ol>
  </div>
  <video id="previewVideo" autoplay muted playsinline style="display:none"></video>
  <canvas id="canvas" style="display:none"></canvas>
</div>
<script>
window.BLUKEWEB_CONFIG = { audio: __AUDIO__, quality: __QUALITY__, fps: __FPS__, portrait: __PORTRAIT__ };
(function () {
  var cfg = window.BLUKEWEB_CONFIG || { audio: false, quality: 1, fps: 1, portrait: true };
  var QUALITY_EDGE = [640, 960, 1280, 0];
  var JPEG_QUALITY = [0.55, 0.68, 0.78, 0.88];
  var FPS_VALUES = [15, 30, 60];
  var videoEl = document.getElementById('previewVideo');
  var canvas = document.getElementById('canvas');
  var ctx = canvas.getContext('2d');
  var statusEl = document.getElementById('status');
  var noteEl = document.getElementById('note');
  var buttonEl = document.getElementById('toggle');
  var addressEl = document.getElementById('address');
  var ws = null;
  var stream = null;
  var audioCtx = null;
  var audioSource = null;
  var audioProcessor = null;
  var audioConnected = false;
  var capturing = false;
  var starting = false;
  var encoding = false;
  var lastFrameTime = 0;

  function setStatus(text, kind) {
    statusEl.textContent = text;
    statusEl.className = 'status' + (kind ? ' ' + kind : '');
  }
  function setNote(text) { noteEl.textContent = text || ''; }
  function updateButton() {
    var active = capturing || starting;
    buttonEl.textContent = active ? '停止投屏服务' : '开始投屏服务';
    buttonEl.className = active ? 'btn stop' : 'btn';
  }
  function copyAddress() {
    var text = (addressEl.textContent || '').trim();
    function fallback() {
      var area = document.createElement('textarea');
      area.value = text;
      document.body.appendChild(area);
      area.select();
      try { document.execCommand('copy'); setNote('地址已复制'); }
      catch (e) { setNote('复制失败，请手动复制地址'); }
      document.body.removeChild(area);
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { setNote('地址已复制'); }, fallback);
    } else { fallback(); }
  }
  window.copyAddress = copyAddress;

  function buildWs() {
    var socket = new WebSocket('wss://' + location.host + '/ws');
    socket.binaryType = 'arraybuffer';
    return socket;
  }
  function connectWs() {
    return new Promise(function (resolve, reject) {
      var socket = buildWs();
      ws = socket;
      var settled = false;
      socket.onopen = function () {
        if (ws !== socket) return;
        settled = true;
        resolve(socket);
      };
      socket.onerror = function () {
        if (!settled) { settled = true; reject(new Error('WebSocket 连接失败')); }
      };
      socket.onclose = function () {
        if (ws === socket) ws = null;
        if (!settled) { settled = true; reject(new Error('WebSocket 已关闭')); return; }
        if (capturing) {
          cleanupCapture();
          updateButton();
          setStatus('连接已断开', 'error');
        }
      };
      socket.onmessage = function (event) {
        try {
          var msg = JSON.parse(event.data);
          if (msg && msg.type === 'config') applyConfig(msg);
        } catch (e) { }
      };
    });
  }
  function applyConfig(msg) {
    if (typeof msg.audio === 'boolean') cfg.audio = msg.audio;
    if (typeof msg.quality === 'number') cfg.quality = msg.quality;
    if (typeof msg.fps === 'number') cfg.fps = msg.fps;
    if (typeof msg.portrait === 'boolean') cfg.portrait = msg.portrait;
    if (!cfg.audio) {
      stopAudioSender();
    } else if (capturing && !audioConnected) {
      if (stream && stream.getAudioTracks().length > 0) {
        startAudioSender(stream);
      } else {
        setNote('已开启声音，请重新点击开始投屏以采集系统音频。');
      }
    }
  }
  function startAudioSender(streamObj) {
    stopAudioSender();
    try {
      var AudioCtor = window.AudioContext || window.webkitAudioContext;
      try { audioCtx = new AudioCtor({ sampleRate: 48000 }); }
      catch (e) { audioCtx = new AudioCtor(); }
      audioSource = audioCtx.createMediaStreamSource(streamObj);
      audioProcessor = audioCtx.createScriptProcessor(1024, 2, 1);
      audioProcessor.onaudioprocess = onAudioProcess;
      audioSource.connect(audioProcessor);
      audioProcessor.connect(audioCtx.destination);
      audioConnected = true;
    } catch (err) {
      stopAudioSender();
      setNote('音频采集不可用：' + (err && err.message ? err.message : '未知错误'));
    }
  }
  function stopAudioSender() {
    if (audioProcessor) {
      audioProcessor.onaudioprocess = null;
      try { audioProcessor.disconnect(); } catch (e) { }
      audioProcessor = null;
    }
    if (audioSource) {
      try { audioSource.disconnect(); } catch (e) { }
      audioSource = null;
    }
    if (audioCtx) {
      try { audioCtx.close(); } catch (e) { }
      audioCtx = null;
    }
    audioConnected = false;
  }
  function onAudioProcess(event) {
    if (!capturing || !cfg.audio || !ws || ws.readyState !== 1 || !audioCtx) return;
    var input = event.inputBuffer;
    var ch0 = input.getChannelData(0);
    var ch1 = input.numberOfChannels > 1 ? input.getChannelData(1) : null;
    var samples = ch0.length;
    var pcm = new Int16Array(samples);
    for (var i = 0; i < samples; i++) {
      var value = ch1 ? (ch0[i] + ch1[i]) * 0.5 : ch0[i];
      if (value > 1) value = 1;
      if (value < -1) value = -1;
      pcm[i] = value < 0 ? value * 0x8000 : value * 0x7fff;
    }
    var dataLen = pcm.byteLength;
    var bodyLen = 25 + dataLen;
    var buf = new ArrayBuffer(4 + bodyLen);
    var dv = new DataView(buf);
    dv.setUint32(0, bodyLen, false);
    var offset = 4;
    dv.setUint8(offset++, 2);
    dv.setUint32(offset, audioCtx.sampleRate, false); offset += 4;
    dv.setUint32(offset, 1, false); offset += 4;
    dv.setUint32(offset, 16, false); offset += 4;
    dv.setBigUint64(offset, BigInt(Math.round(performance.now() * 1000)), false); offset += 8;
    dv.setUint32(offset, dataLen, false); offset += 4;
    new Uint8Array(buf, offset).set(new Uint8Array(pcm.buffer));
    try { ws.send(buf); } catch (e) { }
  }
  function sendVideoFrame(arrayBuffer) {
    var data = new Uint8Array(arrayBuffer);
    var bodyLen = 17 + data.byteLength;
    var buf = new ArrayBuffer(4 + bodyLen);
    var dv = new DataView(buf);
    dv.setUint32(0, bodyLen, false);
    var offset = 4;
    dv.setUint8(offset++, 1);
    dv.setUint8(offset++, 1);
    dv.setUint8(offset++, 0);
    dv.setUint16(offset, 0, false); offset += 2;
    dv.setBigUint64(offset, BigInt(Math.round(performance.now() * 1000)), false); offset += 8;
    dv.setUint32(offset, data.byteLength, false); offset += 4;
    new Uint8Array(buf, offset).set(data);
    try { ws.send(buf); } catch (e) { }
  }
  function videoTick(now) {
    if (!capturing) return;
    requestAnimationFrame(videoTick);
    if (encoding || !ws || ws.readyState !== 1) return;
    var fps = FPS_VALUES[Math.max(0, Math.min(2, cfg.fps | 0))] || 30;
    if (now - lastFrameTime < (1000 / fps) - 1) return;
    if (!videoEl.videoWidth || !videoEl.videoHeight) return;
    lastFrameTime = now;
    var quality = Math.max(0, Math.min(3, cfg.quality | 0));
    var edge = QUALITY_EDGE[quality];
    var sourceLongEdge = Math.max(videoEl.videoWidth, videoEl.videoHeight);
    var scale = edge > 0 ? Math.min(1, edge / sourceLongEdge) : 1;
    var width = Math.max(2, Math.round(videoEl.videoWidth * scale / 2) * 2);
    var height = Math.max(2, Math.round(videoEl.videoHeight * scale / 2) * 2);
    if (canvas.width !== width) canvas.width = width;
    if (canvas.height !== height) canvas.height = height;
    ctx.drawImage(videoEl, 0, 0, width, height);
    encoding = true;
    canvas.toBlob(function (blob) {
      encoding = false;
      if (!blob || !capturing || !ws || ws.readyState !== 1) return;
      blob.arrayBuffer().then(sendVideoFrame).catch(function () { });
    }, 'image/jpeg', JPEG_QUALITY[quality] || 0.7);
  }
  function cleanupCapture() {
    capturing = false;
    starting = false;
    encoding = false;
    stopAudioSender();
    if (stream) {
      stream.getTracks().forEach(function (track) { try { track.stop(); } catch (e) { } });
      stream = null;
    }
    videoEl.srcObject = null;
  }
  function stopCasting(sendStop) {
    var wasActive = capturing || starting;
    if (sendStop && ws && ws.readyState === 1) {
      try { ws.send(JSON.stringify({ type: 'stop' })); } catch (e) { }
    }
    var socket = ws;
    ws = null;
    if (socket) { try { socket.close(); } catch (e) { } }
    cleanupCapture();
    updateButton();
    if (wasActive && sendStop) setStatus('已停止投屏', '');
  }
  async function startCasting() {
    if (capturing || starting) return;
    starting = true;
    updateButton();
    setNote('');
    setStatus('正在请求屏幕共享…', '');
    try {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getDisplayMedia) {
        throw new Error('此浏览器不支持屏幕共享，请使用 Chrome 或 Edge');
      }
      var fps = FPS_VALUES[Math.max(0, Math.min(2, cfg.fps | 0))] || 30;
      var mediaStream;
      try {
        mediaStream = await navigator.mediaDevices.getDisplayMedia({
          video: { frameRate: { ideal: fps } },
          audio: cfg.audio
        });
      } catch (err) {
        if (cfg.audio && (err.name === 'TypeError' || err.name === 'NotSupportedError')) {
          setNote('浏览器不支持同时采集音频，已改为仅视频。');
          mediaStream = await navigator.mediaDevices.getDisplayMedia({
            video: { frameRate: { ideal: fps } },
            audio: false
          });
        } else {
          throw err;
        }
      }
      stream = mediaStream;
      videoEl.srcObject = stream;
      try { await videoEl.play(); } catch (e) { }
      var videoTrack = stream.getVideoTracks()[0];
      if (videoTrack) {
        videoTrack.addEventListener('ended', function () {
          if (capturing) {
            stopCasting(false);
            setStatus('浏览器已停止共享屏幕', 'error');
          }
        });
      }
      setStatus('正在连接手机…', '');
      await connectWs();
      if (cfg.audio) {
        if (stream.getAudioTracks().length > 0) startAudioSender(stream);
        else setNote('未共享系统音频，仅发送画面。');
      }
      capturing = true;
      starting = false;
      encoding = false;
      lastFrameTime = 0;
      updateButton();
      setStatus('投屏中', 'ok');
      requestAnimationFrame(videoTick);
    } catch (err) {
      starting = false;
      var socket = ws;
      ws = null;
      if (socket) { try { socket.close(); } catch (e) { } }
      cleanupCapture();
      var message = err && err.message ? err.message : '未知错误';
      if (err && err.name === 'NotAllowedError') message = '未获得屏幕共享权限';
      if (err && err.name === 'NotFoundError') message = '没有可共享的屏幕或窗口';
      setStatus('连接或捕获失败：' + message, 'error');
      updateButton();
    }
  }
  function onToggleClick() {
    if (capturing || starting) stopCasting(true);
    else startCasting();
  }
  window.onToggleClick = onToggleClick;
  window.addEventListener('beforeunload', function () {
    if (capturing || starting) stopCasting(true);
  });
  updateButton();
})();
</script>
</body>
</html>
"""
    }
}
