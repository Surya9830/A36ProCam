package com.a36procam.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.Surface
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Plug-and-play USB Tethering / LAN streaming server for A36 ProCam Studio (Windows 10/11).
 *
 * Ports:
 *  - 5858 (TCP): Clean Annex-B H.264 / H.265 hardware-encoded video feed (zero UI overlay)
 *  - 5859 (TCP): 48 kHz 16-bit LE mono PCM audio feed from CAMCORDER mic
 *  - 5860 (TCP): Bidirectional JSON-lines control + live telemetry channel
 *  - 5861 (UDP): Auto-discovery beacon broadcast over USB Tethering / Wi-Fi LAN
 */
class WebcamStreamServer(
    private val context: Context,
    private val onRemoteCommand: (JSONObject) -> Unit,
    private val onStatusChanged: (WebcamStatus) -> Unit,
    private val onProvideSnapshotJson: () -> JSONObject,
    private val onRequestKeyframeError: (String) -> Unit
) {

    private val running = AtomicBoolean(false)
    private var currentConfig = WebcamConfig()

    private var videoServerSocket: ServerSocket? = null
    private var audioServerSocket: ServerSocket? = null
    private var controlServerSocket: ServerSocket? = null

    private val videoClients = CopyOnWriteArrayList<Socket>()
    private val audioClients = CopyOnWriteArrayList<Socket>()
    private val controlClients = CopyOnWriteArrayList<BufferedWriter>()

    @Volatile private var encoder: MediaCodec? = null
    @Volatile private var inputSurface: Surface? = null
    @Volatile private var cachedCsd: ByteArray? = null
    @Volatile private var encoderRunning = false
    private var encoderSize: Size = Size(1920, 1080)
    private var encoderFps: Int = 30

    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var audioRunning = false

    @Volatile private var framesSent = 0L
    @Volatile private var bytesInWindow = 0L
    @Volatile private var lastBitrateMs = 0L
    @Volatile private var currentKbps = 0
    @Volatile private var lastCmdLabel = ""

    fun start(config: WebcamConfig) {
        currentConfig = config
        if (running.getAndSet(true)) {
            emitStatus()
            return
        }

        // Video TCP server
        thread(name = "A36WebcamVideoAccept", isDaemon = true) {
            try {
                videoServerSocket = ServerSocket(config.videoPort).apply { reuseAddress = true }
                while (running.get()) {
                    val client = videoServerSocket?.accept() ?: break
                    client.tcpNoDelay = true
                    client.sendBufferSize = 1024 * 1024
                    videoClients.add(client)
                    // Send cached SPS/PPS/VPS immediately so PC latches without waiting
                    cachedCsd?.let { csd ->
                        try {
                            client.getOutputStream().write(csd)
                            client.getOutputStream().flush()
                        } catch (_: Exception) {
                        }
                    }
                    requestSyncFrame()
                    emitStatus()
                }
            } catch (_: Exception) {
            }
        }

        // Audio TCP server
        thread(name = "A36WebcamAudioAccept", isDaemon = true) {
            try {
                audioServerSocket = ServerSocket(config.audioPort).apply { reuseAddress = true }
                while (running.get()) {
                    val client = audioServerSocket?.accept() ?: break
                    client.tcpNoDelay = true
                    audioClients.add(client)
                    if (currentConfig.enableAudio && !audioRunning) startAudioCapture()
                    emitStatus()
                }
            } catch (_: Exception) {
            }
        }

        // Control JSON-lines TCP server
        thread(name = "A36WebcamControlAccept", isDaemon = true) {
            try {
                controlServerSocket = ServerSocket(config.controlPort).apply { reuseAddress = true }
                while (running.get()) {
                    val client = controlServerSocket?.accept() ?: break
                    client.tcpNoDelay = true
                    handleControlClient(client)
                }
            } catch (_: Exception) {
            }
        }

        // UDP Auto-Discovery Beacon for plug-and-play USB Tethering detection on Windows
        thread(name = "A36WebcamDiscovery", isDaemon = true) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (running.get()) {
                    val ips = discoverLocalIps()
                    val payload = JSONObject().apply {
                        put("app", "A36ProCam")
                        put("version", "3.0.0")
                        put("model", Build.MODEL ?: "Galaxy A36")
                        put("videoPort", currentConfig.videoPort)
                        put("audioPort", currentConfig.audioPort)
                        put("controlPort", currentConfig.controlPort)
                        put("ips", JSONArray(ips))
                    }.toString().toByteArray(Charsets.UTF_8)

                    val targets = mutableSetOf("255.255.255.255")
                    ips.forEach { ip ->
                        val parts = ip.split(".")
                        if (parts.size == 4) {
                            targets.add("${parts[0]}.${parts[1]}.${parts[2]}.255")
                        }
                    }
                    targets.forEach { addr ->
                        try {
                            val packet = DatagramPacket(
                                payload,
                                payload.size,
                                InetAddress.getByName(addr),
                                currentConfig.discoveryPort
                            )
                            socket.send(packet)
                        } catch (_: Exception) {
                        }
                    }
                    emitStatus()
                    Thread.sleep(1400L)
                }
            } catch (_: Exception) {
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }
    }

    fun updateConfig(config: WebcamConfig) {
        currentConfig = config
        if (!config.enableAudio && audioRunning) {
            stopAudioCapture()
        } else if (config.enableAudio && audioClients.isNotEmpty() && !audioRunning) {
            startAudioCapture()
        }
        emitStatus()
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        stopVideoEncoder()
        stopAudioCapture()
        videoClients.forEach { runCatching { it.close() } }
        videoClients.clear()
        audioClients.forEach { runCatching { it.close() } }
        audioClients.clear()
        controlClients.forEach { runCatching { it.close() } }
        controlClients.clear()
        runCatching { videoServerSocket?.close() }
        runCatching { audioServerSocket?.close() }
        runCatching { controlServerSocket?.close() }
        videoServerSocket = null
        audioServerSocket = null
        controlServerSocket = null
        emitStatus()
    }

    /**
     * Prepares a fresh hardware MediaCodec surface encoder matching the Camera2 stream size & fps.
     * Caller passes the returned Surface into the Camera2 capture session alongside the preview Surface.
     */
    fun prepareVideoEncoder(size: Size, fps: Int, config: WebcamConfig): Surface? {
        stopVideoEncoder()
        currentConfig = config
        encoderSize = size
        encoderFps = fps.coerceIn(15, 60)
        cachedCsd = null

        return try {
            val mime = config.codec.mime
            val format = MediaFormat.createVideoFormat(mime, size.width, size.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateMbps.coerceIn(4, 100) * 1_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, encoderFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) // 1s GOP for fast recovery & low latency
                setInteger(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000 / encoderFps)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                }
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                )
            }

            val codec = MediaCodec.createEncoderByType(mime)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()

            encoder = codec
            inputSurface = surface
            encoderRunning = true
            lastBitrateMs = System.currentTimeMillis()
            bytesInWindow = 0L

            thread(name = "A36WebcamDrain", isDaemon = true) {
                drainEncoderLoop(codec)
            }
            emitStatus()
            surface
        } catch (e: Exception) {
            onRequestKeyframeError("Encoder init failed: ${e.localizedMessage}")
            null
        }
    }

    fun stopVideoEncoder() {
        encoderRunning = false
        val enc = encoder
        encoder = null
        val surf = inputSurface
        inputSurface = null
        runCatching { enc?.signalEndOfInputStream() }
        runCatching { enc?.stop() }
        runCatching { enc?.release() }
        runCatching { surf?.release() }
        currentKbps = 0
    }

    fun requestSyncFrame() {
        try {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            encoder?.setParameters(params)
        } catch (_: Exception) {
        }
    }

    private fun drainEncoderLoop(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (encoderRunning && encoder === codec) {
            try {
                val idx = codec.dequeueOutputBuffer(info, 20_000L)
                if (idx >= 0) {
                    val outBuf: ByteBuffer? = codec.getOutputBuffer(idx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)

                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            cachedCsd = chunk
                        }

                        if (videoClients.isNotEmpty()) {
                            broadcastBytes(videoClients, chunk)
                            framesSent++
                            bytesInWindow += chunk.size
                            val now = System.currentTimeMillis()
                            if (now - lastBitrateMs >= 1000L) {
                                currentKbps = ((bytesInWindow * 8L) / (now - lastBitrateMs)).toInt()
                                bytesInWindow = 0L
                                lastBitrateMs = now
                                emitStatus()
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                }
            } catch (_: IllegalStateException) {
                break
            } catch (_: Exception) {
            }
        }
    }

    private fun broadcastBytes(clients: CopyOnWriteArrayList<Socket>, data: ByteArray) {
        val dead = mutableListOf<Socket>()
        for (sock in clients) {
            try {
                val out: OutputStream = sock.getOutputStream()
                out.write(data)
            } catch (_: Exception) {
                dead.add(sock)
            }
        }
        if (dead.isNotEmpty()) {
            dead.forEach {
                runCatching { it.close() }
                clients.remove(it)
            }
            emitStatus()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture() {
        if (audioRunning) return
        val sampleRate = 48_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        try {
            val rec = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return
            }
            audioRecord = rec
            audioRunning = true
            rec.startRecording()

            thread(name = "A36WebcamAudioLoop", isDaemon = true) {
                val buf = ByteArray(1920) // 20ms @ 48kHz 16-bit mono
                while (audioRunning && running.get()) {
                    val read = try { rec.read(buf, 0, buf.size) } catch (_: Exception) { -1 }
                    if (read > 0 && audioClients.isNotEmpty()) {
                        val packet = if (read == buf.size) buf else buf.copyOf(read)
                        broadcastBytes(audioClients, packet)
                    }
                }
            }
        } catch (_: Exception) {
            audioRunning = false
        }
    }

    private fun stopAudioCapture() {
        audioRunning = false
        val rec = audioRecord
        audioRecord = null
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
    }

    private fun handleControlClient(socket: Socket) {
        thread(name = "A36WebcamCtrlClient", isDaemon = true) {
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            controlClients.add(writer)
            emitStatus()
            try {
                // Immediately push full capabilities + live state
                sendJsonLine(writer, onProvideSnapshotJson())
                while (running.get() && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    try {
                        val cmd = JSONObject(line)
                        lastCmdLabel = cmd.optString("cmd", "")
                        onRemoteCommand(cmd)
                        emitStatus()
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            } finally {
                controlClients.remove(writer)
                runCatching { socket.close() }
                emitStatus()
            }
        }
    }

    fun broadcastStateJson(json: JSONObject) {
        val dead = mutableListOf<BufferedWriter>()
        val line = json.toString() + "\n"
        for (w in controlClients) {
            try {
                w.write(line)
                w.flush()
            } catch (_: Exception) {
                dead.add(w)
            }
        }
        dead.forEach { controlClients.remove(it) }
    }

    private fun sendJsonLine(w: BufferedWriter, json: JSONObject) {
        try {
            w.write(json.toString() + "\n")
            w.flush()
        } catch (_: Exception) {
        }
    }

    private fun emitStatus() {
        val ips = discoverLocalIps()
        onStatusChanged(
            WebcamStatus(
                isServerRunning = running.get(),
                localIps = ips,
                primaryIp = ips.firstOrNull() ?: "Enable USB Tethering",
                isVideoClientConnected = videoClients.isNotEmpty(),
                isAudioClientConnected = audioClients.isNotEmpty(),
                isControlClientConnected = controlClients.isNotEmpty(),
                encodedKbps = currentKbps,
                framesSent = framesSent,
                activeStreamLabel = "${encoderSize.width}×${encoderSize.height} ${encoderFps}p ${currentConfig.codec.label}",
                lastRemoteCommand = lastCmdLabel
            )
        )
    }

    /**
     * Prioritizes USB Tethering interfaces (rndis/ncm/usb/eth) over Wi-Fi so the user gets
     * the true zero-interference USB IP right at the top!
     */
    fun discoverLocalIps(): List<String> {
        val usbIps = mutableListOf<String>()
        val otherIps = mutableListOf<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                val name = ni.name.lowercase()
                val isUsb = name.contains("rndis") || name.contains("ncm") ||
                    name.contains("usb") || name.contains("eth")
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isUsb) usbIps.add(ip) else otherIps.add(ip)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return (usbIps + otherIps).distinct()
    }
}
