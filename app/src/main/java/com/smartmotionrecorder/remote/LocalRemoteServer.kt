package com.smartmotionrecorder.remote

import com.smartmotionrecorder.util.SnapshotRepository
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class LocalRemoteServer(
    private val handler: Handler
) {
    interface Handler {
        fun onStatus(): RemoteStatus
        fun onStart(): RemoteResult
        fun onStop(): RemoteResult
        fun onGetSchedule(): ScheduleSettings
        fun onUpdateSchedule(schedule: ScheduleSettings): RemoteResult
        fun onToggleCamera(): RemoteResult
        fun onToggleTorch(): RemoteResult
        fun onUpdateTuning(tuning: TuningSettings): RemoteResult
        fun onGetLogs(): List<String>
        fun onGetRecordings(): List<RecordingItem>
        fun onOpenRecording(id: String): RecordingStream?
    }

    data class RemoteStatus(
        val monitoring: Boolean,
        val recording: Boolean,
        val mode: String?,
        val coins: Int,
        val lastFile: String?,
        val useBackCamera: Boolean,
        val torchEnabled: Boolean,
        val torchAvailable: Boolean,
        val motionRatio: Float,
        val motionThreshold: Float,
        val stopDelayMs: Int,
        val autoExposureLock: Boolean,
        val appVisible: Boolean
    )

    data class ScheduleSettings(
        val enabled: Boolean,
        val startMinutes: Int,
        val endMinutes: Int,
        val backgroundOnly: Boolean
    )

    data class TuningSettings(
        val motionRatioThreshold: Float,
        val stopDelayMs: Int,
        val autoExposureLock: Boolean
    )

    data class RecordingItem(
        val id: String,
        val name: String,
        val sizeBytes: Long,
        val modifiedMs: Long
    )

    data class RecordingStream(
        val name: String,
        val sizeBytes: Long,
        val openStream: () -> InputStream?
    )

    data class RemoteResult(
        val ok: Boolean,
        val message: String
    )

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private var currentPort: Int = -1
    private var pin: String? = null
    private var startedAtMs: Long = 0L
    private val lifecycleLock = Any()

    fun start(port: Int, pin: String?) {
        val normalizedPin = pin?.takeIf { it.isNotBlank() }
        synchronized(lifecycleLock) {
            if (running && currentPort == port) {
                this.pin = normalizedPin
                return
            }
            stopLocked()
            this.pin = normalizedPin
            this.currentPort = port
            this.startedAtMs = System.currentTimeMillis()
            running = true
            val pool = Executors.newCachedThreadPool()
            executor = pool
            pool.execute {
                try {
                    val socket = ServerSocket().apply {
                        reuseAddress = true
                        bind(java.net.InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 50)
                    }
                    serverSocket = socket
                    while (running) {
                        val client = socket.accept() ?: break
                        pool.execute { handleClient(client) }
                    }
                } catch (_: Exception) {
                    running = false
                }
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        running = false
        currentPort = -1
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        executor?.shutdownNow()
        executor = null
        serverSocket = null
    }

    fun isRunning(): Boolean = running

    fun matchesConfig(port: Int, pin: String?): Boolean {
        val normalizedPin = pin?.takeIf { it.isNotBlank() }
        return running && currentPort == port && this.pin == normalizedPin
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 10_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val uri = parts[1]
                val path = uri.substringBefore("?")
                val query = parseQuery(uri.substringAfter("?", ""))
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(":")
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                    }
                }

                if (method == "OPTIONS") {
                    writeTextResponse(client, 200, "text/plain", "")
                    return
                }

                // Serve main web UI shell even when PIN is configured so users get an interactive PIN lock screen.
                if (path == "/" || path == "/index.html") {
                    writeTextResponse(client, 200, "text/html", buildHtmlPage())
                    return
                }

                if (path == "/ping") {
                    writeJsonResponse(client, 200, """{"ok":true,"pinRequired":${pin != null}}""")
                    return
                }

                val pinHeader = headers["x-pin"]
                val pinQuery = query["pin"]
                if (pin != null && pin != pinHeader && pin != pinQuery) {
                    writeJsonResponse(client, 403, """{"ok":false,"pinRequired":true,"message":"PIN salah atau diperlukan"}""")
                    return
                }

                when (path) {
                    "/auth" -> {
                        writeJsonResponse(client, 200, """{"ok":true,"pinRequired":${pin != null},"message":"Autentikasi berhasil"}""")
                    }
                    "/status" -> {
                        val status = handler.onStatus()
                        val camera = if (status.useBackCamera) "back" else "front"
                        val lastName = status.lastFile?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()
                        val ageMs = SnapshotRepository.ageMs()
                        val safeAgeMs = if (ageMs == Long.MAX_VALUE) -1L else ageMs
                        val uptimeSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
                        val body = buildString {
                            append('{')
                            append("\"monitoring\":").append(status.monitoring).append(',')
                            append("\"recording\":").append(status.recording).append(',')
                            append("\"mode\":\"").append(escapeJson(status.mode ?: "")).append("\",")
                            append("\"coins\":").append(status.coins).append(',')
                            append("\"lastFile\":\"").append(escapeJson(status.lastFile ?: "")).append("\",")
                            append("\"lastFileName\":\"").append(escapeJson(lastName)).append("\",")
                            append("\"camera\":\"").append(camera).append("\",")
                            append("\"torchEnabled\":").append(status.torchEnabled).append(',')
                            append("\"torchAvailable\":").append(status.torchAvailable).append(',')
                            append("\"motionRatio\":").append(status.motionRatio).append(',')
                            append("\"motionThreshold\":").append(status.motionThreshold).append(',')
                            append("\"stopDelayMs\":").append(status.stopDelayMs).append(',')
                            append("\"autoExposureLock\":").append(status.autoExposureLock).append(',')
                            append("\"appVisible\":").append(status.appVisible).append(',')
                            append("\"snapshotAgeMs\":").append(safeAgeMs).append(',')
                            append("\"uptimeSec\":").append(uptimeSec).append(',')
                            append("\"pinRequired\":").append(pin != null)
                            append('}')
                        }
                        writeJsonResponse(client, 200, body)
                    }
                    "/snapshot" -> {
                        val jpeg = SnapshotRepository.get()
                        if (jpeg == null) {
                            writeJsonResponse(client, 204, """{"ok":false}""")
                        } else {
                            writeBinaryResponse(client, 200, "image/jpeg", jpeg)
                        }
                    }
                    "/start" -> {
                        val result = handler.onStart()
                        writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                    }
                    "/stop" -> {
                        val result = handler.onStop()
                        writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                    }
                    "/switch" -> {
                        val result = handler.onToggleCamera()
                        writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                    }
                    "/torch" -> {
                        val result = handler.onToggleTorch()
                        writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                    }
                    "/tuning" -> {
                        if (method == "POST") {
                            val current = handler.onStatus()
                            val threshold = query["threshold"]?.toFloatOrNull()?.coerceIn(0.001f, 0.2f)
                                ?: current.motionThreshold
                            val stopDelayMs = query["stopDelayMs"]?.toIntOrNull()?.coerceIn(60_000, 600_000)
                                ?: current.stopDelayMs
                            val aeLock = parseBool(query["aeLock"]) ?: current.autoExposureLock
                            val result = handler.onUpdateTuning(
                                TuningSettings(
                                    motionRatioThreshold = threshold,
                                    stopDelayMs = stopDelayMs,
                                    autoExposureLock = aeLock
                                )
                            )
                            writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                        } else {
                            val current = handler.onStatus()
                            writeJsonResponse(
                                client,
                                200,
                                """{"motionThreshold":${current.motionThreshold},"stopDelayMs":${current.stopDelayMs},"autoExposureLock":${current.autoExposureLock}}"""
                            )
                        }
                    }
                    "/schedule" -> {
                        if (method == "POST") {
                            val current = handler.onGetSchedule()
                            val enabled = parseBool(query["enabled"]) ?: current.enabled
                            val start = parseTimeToMinutes(query["start"])?.coerceIn(0, 1439) ?: current.startMinutes
                            val end = parseTimeToMinutes(query["end"])?.coerceIn(0, 1439) ?: current.endMinutes
                            val bg = parseBool(query["bg"]) ?: current.backgroundOnly
                            val result = handler.onUpdateSchedule(
                                ScheduleSettings(
                                    enabled = enabled,
                                    startMinutes = start,
                                    endMinutes = end,
                                    backgroundOnly = bg
                                )
                            )
                            writeJsonResponse(client, 200, """{"ok":${result.ok},"message":"${escapeJson(result.message)}"}""")
                        } else {
                            val schedule = handler.onGetSchedule()
                            val body = """{"enabled":${schedule.enabled},"startMinutes":${schedule.startMinutes},"endMinutes":${schedule.endMinutes},"backgroundOnly":${schedule.backgroundOnly}}"""
                            writeJsonResponse(client, 200, body)
                        }
                    }
                    "/logs" -> {
                        val entries = handler.onGetLogs()
                        val jsonArray = entries.joinToString(prefix = "[", postfix = "]") {
                            "\"${escapeJson(it)}\""
                        }
                        writeJsonResponse(client, 200, """{"logs":$jsonArray}""")
                    }
                    "/recordings" -> {
                        val items = handler.onGetRecordings()
                        val jsonArray = items.joinToString(prefix = "[", postfix = "]") { item ->
                            """{"id":"${escapeJson(item.id)}","name":"${escapeJson(item.name)}","sizeBytes":${item.sizeBytes},"modifiedMs":${item.modifiedMs}}"""
                        }
                        writeJsonResponse(client, 200, """{"recordings":$jsonArray}""")
                    }
                    "/video" -> {
                        val id = query["id"]
                        val rec = if (!id.isNullOrBlank()) handler.onOpenRecording(id) else null
                        if (rec == null) {
                            writeJsonResponse(client, 404, """{"ok":false,"message":"Video tidak ditemukan"}""")
                        } else {
                            val download = parseBool(query["download"]) == true
                            writeVideoStreamResponse(client, rec, headers["range"], download)
                        }
                    }
                    else -> writeJsonResponse(client, 404, """{"ok":false,"message":"Endpoint tidak ditemukan"}""")
                }
            } catch (_: Exception) {
                // Socket closed or client aborted
            }
        }
    }

    private fun writeJsonResponse(socket: Socket, code: Int, body: String) {
        writeTextResponse(socket, code, "application/json", body)
    }

    private fun writeTextResponse(socket: Socket, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(statusText(code)).append("\r\n")
            append("Content-Type: ").append(contentType).append("; charset=utf-8\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: X-PIN, Content-Type\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (bytes.isNotEmpty()) {
            out.write(bytes)
        }
        out.flush()
    }

    private fun writeBinaryResponse(socket: Socket, code: Int, contentType: String, body: ByteArray) {
        val out = socket.getOutputStream()
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(statusText(code)).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun writeVideoStreamResponse(
        socket: Socket,
        recording: RecordingStream,
        rangeHeader: String?,
        download: Boolean
    ) {
        val total = recording.sizeBytes
        val rawStream = recording.openStream()
        if (rawStream == null || total <= 0L) {
            rawStream?.close()
            writeJsonResponse(socket, 404, """{"ok":false,"message":"Gagal membuka file video"}""")
            return
        }

        var start = 0L
        var end = total - 1
        var isPartial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val rangeSpec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
            val dash = rangeSpec.indexOf('-')
            if (dash >= 0) {
                val startPart = rangeSpec.substring(0, dash).trim()
                val endPart = rangeSpec.substring(dash + 1).trim()
                val parsedStart = startPart.toLongOrNull()
                val parsedEnd = endPart.toLongOrNull()
                if (parsedStart != null) {
                    start = parsedStart.coerceIn(0L, total - 1)
                    end = parsedEnd?.coerceIn(start, total - 1) ?: (total - 1)
                    isPartial = true
                } else if (parsedEnd != null) {
                    val suffix = parsedEnd.coerceAtMost(total)
                    start = (total - suffix).coerceAtLeast(0L)
                    end = total - 1
                    isPartial = true
                }
            }
        }

        val contentLength = (end - start + 1).coerceAtLeast(0L)
        val out = socket.getOutputStream()
        val code = if (isPartial) 206 else 200
        val disposition = if (download) "attachment" else "inline"
        val safeName = recording.name.replace("\"", "_")
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(statusText(code)).append("\r\n")
            append("Content-Type: video/mp4\r\n")
            append("Content-Disposition: ").append(disposition).append("; filename=\"").append(safeName).append("\"\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: ").append(contentLength).append("\r\n")
            if (isPartial) {
                append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n")
            }
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))

        BufferedInputStream(rawStream).use { input ->
            var toSkip = start
            while (toSkip > 0) {
                val skipped = input.skip(toSkip)
                if (skipped <= 0) {
                    if (input.read() == -1) break
                    toSkip -= 1
                } else {
                    toSkip -= skipped
                }
            }
            val buffer = ByteArray(16 * 1024)
            var remaining = contentLength
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read == -1) break
                out.write(buffer, 0, read)
                remaining -= read
            }
        }
        out.flush()
    }

    private fun statusText(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        206 -> "Partial Content"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        else -> "OK"
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { part ->
            val idx = part.indexOf("=")
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(part.substring(0, idx), "UTF-8")
            val value = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            key to value
        }.toMap()
    }

    private fun parseTimeToMinutes(value: String?): Int? {
        if (value.isNullOrBlank()) return null
        return if (value.contains(":")) {
            val parts = value.split(":")
            if (parts.size < 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            (hour.coerceIn(0, 23) * 60) + minute.coerceIn(0, 59)
        } else {
            value.filter { it.isDigit() }.toIntOrNull()
        }
    }

    private fun parseBool(value: String?): Boolean? {
        if (value.isNullOrBlank()) return null
        return when (value.lowercase()) {
            "1", "true", "yes", "on" -> true
            "0", "false", "no", "off" -> false
            else -> null
        }
    }

    private fun buildHtmlPage(): String {
        return """
<!DOCTYPE html>
<html lang="id">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width, initial-scale=1"/>
  <title>Smart Motion Recorder · Remote</title>
  <style>
    :root {
      --bg: #090d16;
      --bg-elev: #0e1525;
      --card: #131b2e;
      --card-elev: #1a243d;
      --input: #0f1627;
      --border: #263352;
      --border-sub: #1b253e;
      --cyan: #22d3ee;
      --cyan-bg: #0e3a4a;
      --indigo: #818cf8;
      --indigo-bg: #232859;
      --green: #10b981;
      --green-bg: #0a2e24;
      --red: #ef4444;
      --red-bg: #3b1219;
      --amber: #f59e0b;
      --amber-bg: #36260a;
      --text: #f1f5f9;
      --text-sec: #94a3b8;
      --text-muted: #64748b;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      background: radial-gradient(circle at top, #121c33 0%, var(--bg) 60%);
      color: var(--text);
      min-height: 100vh;
      padding: 16px;
      line-height: 1.45;
    }
    .container { max-width: 1120px; margin: 0 auto; display: flex; flex-direction: column; gap: 16px; }
    .topbar {
      display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between;
      background: var(--card); border: 1px solid var(--border); border-radius: 18px; padding: 14px 18px;
    }
    .brand { display: flex; align-items: center; gap: 12px; }
    .brand-icon {
      width: 42px; height: 42px; border-radius: 12px; background: var(--cyan-bg);
      color: var(--cyan); display: grid; place-items: center; font-weight: 800; font-size: 18px;
      border: 1px solid rgba(34,211,238,0.3);
    }
    .brand h1 { font-size: 18px; font-weight: 700; letter-spacing: -0.2px; }
    .brand p { font-size: 12px; color: var(--text-sec); }
    .badges { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .pill {
      display: inline-flex; align-items: center; gap: 6px; padding: 6px 12px;
      border-radius: 999px; font-size: 12px; font-weight: 600; border: 1px solid var(--border);
      background: var(--card-elev); color: var(--text);
    }
    .pill.idle { background: #1e293b; color: var(--text-sec); }
    .pill.mon { background: var(--green-bg); color: var(--green); border-color: rgba(16,185,129,0.4); }
    .pill.rec { background: var(--red-bg); color: var(--red); border-color: rgba(239,68,68,0.45); }
    .pill.coin { background: var(--amber-bg); color: var(--amber); border-color: rgba(245,158,11,0.4); }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: currentColor; }
    .pulse { animation: pulse 1.2s ease-in-out infinite; }
    @keyframes pulse { 0%,100% { opacity: 1; } 50% { opacity: 0.3; } }

    .grid { display: grid; grid-template-columns: 1.35fr 1fr; gap: 16px; }
    @media (max-width: 860px) { .grid { grid-template-columns: 1fr; } }

    .stack { display: flex; flex-direction: column; gap: 16px; }
    .card {
      background: var(--card); border: 1px solid var(--border); border-radius: 20px; padding: 16px;
      display: flex; flex-direction: column; gap: 12px;
    }
    .card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
    .card-title { font-size: 15px; font-weight: 700; color: var(--text); }
    .card-sub { font-size: 12px; color: var(--text-sec); }

    .viewport {
      position: relative; width: 100%; aspect-ratio: 16/10; background: #04070d;
      border-radius: 14px; overflow: hidden; border: 1px solid var(--border);
      display: grid; place-items: center;
    }
    .viewport img { width: 100%; height: 100%; object-fit: cover; display: none; }
    .viewport.has-frame img { display: block; }
    .viewport-empty {
      display: flex; flex-direction: column; align-items: center; gap: 8px;
      color: var(--text-sec); font-size: 13px; text-align: center; padding: 20px;
    }
    .viewport.has-frame .viewport-empty { display: none; }
    .hud-top {
      position: absolute; top: 10px; left: 10px; right: 10px;
      display: flex; justify-content: space-between; align-items: center; gap: 8px; pointer-events: none;
    }
    .hud-tag {
      background: rgba(6,10,18,0.78); backdrop-filter: blur(8px);
      border: 1px solid rgba(255,255,255,0.14); border-radius: 999px;
      padding: 4px 10px; font-size: 11px; font-weight: 600; color: var(--text);
    }

    .meter-box { display: flex; flex-direction: column; gap: 6px; }
    .meter-meta { display: flex; justify-content: space-between; font-size: 12px; color: var(--text-sec); font-variant-numeric: tabular-nums; }
    .meter-track { height: 7px; border-radius: 999px; background: rgba(255,255,255,0.08); overflow: hidden; }
    .meter-fill { height: 100%; width: 0%; border-radius: 999px; background: var(--cyan); transition: width .2s ease, background .2s ease; }

    .controls { display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px; }
    .btn {
      appearance: none; border: 1px solid var(--border); border-radius: 12px; padding: 11px 14px;
      font-size: 13px; font-weight: 600; cursor: pointer; display: inline-flex;
      align-items: center; justify-content: center; gap: 8px; transition: transform .08s ease, opacity .15s ease, background .15s ease;
      background: var(--card-elev); color: var(--text);
    }
    .btn:hover:not(:disabled) { opacity: 0.92; }
    .btn:active:not(:disabled) { transform: scale(0.98); }
    .btn:disabled { opacity: 0.45; cursor: not-allowed; }
    .btn-primary { background: var(--cyan); color: #042029; border-color: transparent; }
    .btn-danger { background: var(--red); color: #fff; border-color: transparent; }
    .btn-indigo { background: var(--indigo-bg); color: #e0e7ff; border-color: rgba(129,140,248,0.45); }
    .btn-amber { background: var(--amber-bg); color: var(--amber); border-color: rgba(245,158,11,0.45); }
    .btn-sm { padding: 7px 11px; font-size: 12px; border-radius: 10px; }
    .span-2 { grid-column: span 2; }

    .form-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .field { display: flex; flex-direction: column; gap: 5px; font-size: 12px; color: var(--text-sec); }
    input[type="time"], input[type="password"], input[type="number"], select {
      background: var(--input); border: 1px solid var(--border); color: var(--text);
      border-radius: 10px; padding: 9px 11px; font-size: 13px; outline: none; width: 100%;
    }
    input[type="range"] { width: 100%; accent-color: var(--cyan); }
    .toggle-row {
      display: flex; align-items: center; justify-content: space-between; gap: 10px;
      padding: 8px 10px; background: var(--input); border: 1px solid var(--border-sub); border-radius: 10px;
      font-size: 13px; cursor: pointer;
    }
    .toggle-row input { width: 17px; height: 17px; accent-color: var(--cyan); cursor: pointer; }

    .list { display: flex; flex-direction: column; gap: 8px; max-height: 250px; overflow-y: auto; }
    .list-item {
      display: flex; align-items: center; justify-content: space-between; gap: 10px;
      padding: 9px 11px; background: var(--input); border: 1px solid var(--border-sub); border-radius: 10px;
      font-size: 12px;
    }
    .list-item-name { font-weight: 600; color: var(--text); word-break: break-all; }
    .list-item-meta { color: var(--text-sec); font-size: 11px; }
    .log-entry {
      display: flex; align-items: flex-start; gap: 8px; padding: 7px 10px;
      background: var(--input); border-radius: 9px; font-size: 12px; color: var(--text);
      border: 1px solid var(--border-sub);
    }
    .log-dot { width: 7px; height: 7px; border-radius: 50%; margin-top: 5px; flex-shrink: 0; background: var(--cyan); }
    .log-dot.err { background: var(--red); }
    .log-dot.rec { background: var(--amber); }
    .log-dot.ok { background: var(--green); }

    .toast {
      position: fixed; bottom: 18px; right: 18px; z-index: 50;
      background: var(--card-elev); color: var(--text); border: 1px solid var(--border);
      padding: 10px 16px; border-radius: 12px; font-size: 13px; font-weight: 500;
      box-shadow: 0 12px 28px rgba(0,0,0,0.45); opacity: 0; transform: translateY(10px);
      transition: all .2s ease; pointer-events: none;
    }
    .toast.show { opacity: 1; transform: translateY(0); }
    .toast.err { border-color: rgba(239,68,68,0.6); color: #fecaca; }

    .overlay {
      position: fixed; inset: 0; background: rgba(4,7,14,0.86); backdrop-filter: blur(8px);
      display: none; place-items: center; padding: 16px; z-index: 60;
    }
    .overlay.show { display: grid; }
    .modal {
      width: 100%; max-width: 460px; background: var(--card); border: 1px solid var(--border);
      border-radius: 20px; padding: 20px; display: flex; flex-direction: column; gap: 14px;
    }
    .modal-wide { max-width: 780px; }
    video { width: 100%; border-radius: 12px; background: #000; max-height: 70vh; }
  </style>
</head>
<body>
  <div class="container">
    <header class="topbar">
      <div class="brand">
        <div class="brand-icon">SM</div>
        <div>
          <h1>Smart Motion Recorder</h1>
          <p id="connMeta">Kontrol Remote Lokal · Menghubungkan...</p>
        </div>
      </div>
      <div class="badges">
        <span class="pill idle" id="statusPill"><span class="dot"></span><span id="statusText">SIAGA</span></span>
        <span class="pill" id="cameraPill">Kamera: -</span>
        <span class="pill coin" id="coinPill">Koin: -</span>
      </div>
    </header>

    <main class="grid">
      <section class="stack">
        <div class="card">
          <div class="card-head">
            <div>
              <div class="card-title">Pratinjau Kamera Langsung</div>
              <div class="card-sub" id="snapshotMeta">Menunggu frame terbaru...</div>
            </div>
            <div style="display:flex; gap:8px; align-items:center;">
              <select id="fpsSelect" style="width:auto; padding:6px 10px; font-size:12px;">
                <option value="300">0.3 dtk</option>
                <option value="500" selected>0.5 dtk</option>
                <option value="1000">1 dtk</option>
                <option value="2000">2 dtk</option>
                <option value="0">Jeda</option>
              </select>
              <button class="btn btn-sm" onclick="refreshSnapshot(true)">Ambil Frame</button>
            </div>
          </div>

          <div class="viewport" id="viewport">
            <img id="snapshotImg" alt="Live camera snapshot"/>
            <div class="viewport-empty">
              <div>Belum ada frame kamera</div>
              <div style="font-size:11px; color:var(--text-muted);">Pastikan izin kamera sudah diberikan di perangkat.</div>
            </div>
            <div class="hud-top">
              <span class="hud-tag" id="modeTag">MODE: -</span>
              <span class="hud-tag" id="uptimeTag">UPTIME: 0s</span>
            </div>
          </div>

          <div class="meter-box">
            <div class="meter-meta">
              <span>Intensitas Gerakan</span>
              <span id="motionValue">0.000 / 0.030</span>
            </div>
            <div class="meter-track">
              <div class="meter-fill" id="motionFill"></div>
            </div>
          </div>

          <div class="controls">
            <button class="btn btn-primary span-2" id="startStopBtn" onclick="toggleMonitoring()">Mulai Monitoring (-1 koin)</button>
            <button class="btn btn-indigo" onclick="actionPost('/switch')">Ganti Kamera</button>
            <button class="btn" id="torchBtn" onclick="actionPost('/torch')">Senter: -</button>
            <button class="btn span-2" onclick="refreshAll()">Segarkan Status & Data</button>
          </div>
        </div>

        <div class="card">
          <div class="card-head">
            <div>
              <div class="card-title">Rekaman Tersimpan</div>
              <div class="card-sub" id="lastFileSub">Putar atau unduh video langsung dari perangkat</div>
            </div>
            <button class="btn btn-sm" onclick="loadRecordings()">Refresh</button>
          </div>
          <div class="list" id="recordingsList">
            <div class="list-item"><span class="list-item-meta">Memuat daftar rekaman...</span></div>
          </div>
        </div>
      </section>

      <aside class="stack">
        <div class="card">
          <div class="card-head">
            <div>
              <div class="card-title">Kalibrasi Deteksi Cepat</div>
              <div class="card-sub">Sinkron langsung dengan pengaturan kamera</div>
            </div>
          </div>
          <div class="field">
            <div style="display:flex; justify-content:space-between;">
              <span>Ambang rasio gerakan</span>
              <strong id="threshLabel">0.030</strong>
            </div>
            <input type="range" id="threshRange" min="0.001" max="0.200" step="0.001" value="0.030"
              oninput="document.getElementById('threshLabel').innerText = Number(this.value).toFixed(3)"/>
          </div>
          <div class="field">
            <div style="display:flex; justify-content:space-between;">
              <span>Jeda henti otomatis (menit)</span>
              <strong id="delayLabel">1 mnt</strong>
            </div>
            <input type="range" id="delayRange" min="1" max="10" step="1" value="1"
              oninput="document.getElementById('delayLabel').innerText = this.value + ' mnt'"/>
          </div>
          <label class="toggle-row">
            <span>Auto Exposure Lock</span>
            <input type="checkbox" id="aeLockInput"/>
          </label>
          <button class="btn btn-indigo" onclick="saveTuning()">Simpan Kalibrasi</button>
        </div>

        <div class="card">
          <div class="card-head">
            <div>
              <div class="card-title">Jadwal Otomatis</div>
              <div class="card-sub">Jadwal aktif saat aplikasi terbuka</div>
            </div>
          </div>
          <label class="toggle-row">
            <span>Aktifkan Jadwal</span>
            <input type="checkbox" id="scheduleEnabled"/>
          </label>
          <div class="form-grid">
            <label class="field">Mulai <input type="time" id="scheduleStart"/></label>
            <label class="field">Selesai <input type="time" id="scheduleEnd"/></label>
          </div>
          <label class="toggle-row">
            <span>Gunakan mode BG saja</span>
            <input type="checkbox" id="scheduleBg"/>
          </label>
          <button class="btn btn-indigo" onclick="saveSchedule()">Simpan Jadwal</button>
        </div>

        <div class="card">
          <div class="card-head">
            <div>
              <div class="card-title">Log Aktivitas</div>
              <div class="card-sub" id="logCountSub">Menunggu aktivitas...</div>
            </div>
            <button class="btn btn-sm" onclick="loadLogs()">Refresh</button>
          </div>
          <div class="list" id="logsList">
            <div class="log-entry"><span>Belum ada log.</span></div>
          </div>
        </div>
      </aside>
    </main>
  </div>

  <div class="overlay" id="pinOverlay">
    <div class="modal">
      <div class="card-title" style="font-size:18px;">Autentikasi PIN Diperlukan</div>
      <div class="card-sub">Masukkan PIN kontrol remote yang diatur di aplikasi untuk melanjutkan.</div>
      <input type="password" id="pinInput" placeholder="Masukkan PIN" onkeydown="if(event.key==='Enter') submitPin()"/>
      <div id="pinError" style="color:var(--red); font-size:12px; display:none;"></div>
      <button class="btn btn-primary" onclick="submitPin()">Buka Kontrol Remote</button>
    </div>
  </div>

  <div class="overlay" id="videoOverlay" onclick="if(event.target===this) closeVideo()">
    <div class="modal modal-wide">
      <div class="card-head">
        <div class="card-title" id="videoModalTitle">Pemutar Video</div>
        <button class="btn btn-sm" onclick="closeVideo()">Tutup</button>
      </div>
      <video id="videoPlayer" controls autoplay playsinline></video>
    </div>
  </div>

  <div class="toast" id="toast"></div>

  <script>
    const params = new URLSearchParams(window.location.search);
    let currentPin = params.get('pin') || sessionStorage.getItem('smr_pin') || '';
    if (params.get('pin')) sessionStorage.setItem('smr_pin', currentPin);

    let lastStatus = null;
    let snapshotInFlight = false;
    let snapshotTimer = null;
    let tuningDirty = false;

    function apiHeaders() {
      return currentPin ? { 'X-PIN': currentPin } : {};
    }

    function withPin(path) {
      if (!currentPin) return path;
      return path + (path.includes('?') ? '&' : '?') + 'pin=' + encodeURIComponent(currentPin);
    }

    function showToast(msg, isError) {
      const el = document.getElementById('toast');
      el.textContent = msg;
      el.className = 'toast show' + (isError ? ' err' : '');
      clearTimeout(showToast._t);
      showToast._t = setTimeout(() => { el.className = 'toast'; }, 2800);
    }

    function showPinOverlay(errMsg) {
      document.getElementById('pinOverlay').classList.add('show');
      const err = document.getElementById('pinError');
      if (errMsg) {
        err.textContent = errMsg;
        err.style.display = 'block';
      } else {
        err.style.display = 'none';
      }
    }

    async function submitPin() {
      const val = document.getElementById('pinInput').value.trim();
      currentPin = val;
      const res = await fetch('/auth', { method: 'POST', headers: apiHeaders() });
      if (res.status === 403) {
        showPinOverlay('PIN tidak valid. Coba lagi.');
        return;
      }
      sessionStorage.setItem('smr_pin', val);
      document.getElementById('pinOverlay').classList.remove('show');
      refreshAll();
    }

    async function apiFetch(path, options) {
      const opts = Object.assign({}, options || {});
      opts.headers = Object.assign({}, opts.headers || {}, apiHeaders());
      const res = await fetch(path, opts);
      if (res.status === 403) {
        showPinOverlay('');
        throw new Error('PIN required');
      }
      return res;
    }

    async function actionPost(path) {
      try {
        const res = await apiFetch(path, { method: 'POST' });
        const json = await res.json();
        showToast(json.message || (json.ok ? 'Berhasil' : 'Gagal'), !json.ok);
        await loadStatus();
        loadLogs();
      } catch (e) {
        if (e.message !== 'PIN required') showToast('Koneksi gagal', true);
      }
    }

    function toggleMonitoring() {
      if (lastStatus && lastStatus.monitoring) {
        actionPost('/stop');
      } else {
        actionPost('/start');
      }
    }

    async function loadStatus() {
      try {
        const res = await apiFetch('/status');
        const s = await res.json();
        lastStatus = s;

        const pill = document.getElementById('statusPill');
        const statusText = document.getElementById('statusText');
        const dot = pill.querySelector('.dot');
        if (s.recording) {
          pill.className = 'pill rec';
          statusText.textContent = 'MEREKAM';
          dot.classList.add('pulse');
        } else if (s.monitoring) {
          pill.className = 'pill mon';
          statusText.textContent = 'MONITORING';
          dot.classList.add('pulse');
        } else {
          pill.className = 'pill idle';
          statusText.textContent = 'SIAGA';
          dot.classList.remove('pulse');
        }

        document.getElementById('cameraPill').textContent = 'Kamera: ' + (s.camera === 'back' ? 'Belakang' : 'Depan');
        document.getElementById('coinPill').textContent = 'Koin: ' + s.coins;
        document.getElementById('modeTag').textContent = 'MODE: ' + (s.monitoring ? (s.mode === 'bg' ? 'BACKGROUND' : 'FOREGROUND') : 'IDLE');
        document.getElementById('uptimeTag').textContent = 'UPTIME: ' + formatUptime(s.uptimeSec || 0);
        document.getElementById('connMeta').textContent = 'Terhubung · ' + (s.appVisible ? 'Layar Aplikasi Aktif' : 'Mode Latar Belakang');

        const btn = document.getElementById('startStopBtn');
        if (s.monitoring) {
          btn.className = 'btn btn-danger span-2';
          btn.textContent = 'Hentikan Monitoring';
        } else {
          btn.className = 'btn btn-primary span-2';
          btn.textContent = 'Mulai Monitoring (-1 koin)';
        }

        const torchBtn = document.getElementById('torchBtn');
        torchBtn.disabled = !s.torchAvailable;
        torchBtn.className = s.torchEnabled ? 'btn btn-amber' : 'btn';
        torchBtn.textContent = !s.torchAvailable ? 'Senter: Tidak ada' : (s.torchEnabled ? 'Senter: NYALA' : 'Senter: MATI');

        const ratio = Number(s.motionRatio || 0);
        const thresh = Number(s.motionThreshold || 0.03);
        const maxScale = Math.max(thresh * 3, 0.12);
        const pct = Math.min(100, Math.max(0, (ratio / maxScale) * 100));
        const fill = document.getElementById('motionFill');
        fill.style.width = pct.toFixed(1) + '%';
        fill.style.background = ratio >= thresh ? 'var(--red)' : (ratio >= thresh * 0.65 ? 'var(--amber)' : 'var(--cyan)');
        document.getElementById('motionValue').textContent = ratio.toFixed(3) + ' / ' + thresh.toFixed(3);

        if (s.lastFileName) {
          document.getElementById('lastFileSub').textContent = 'Terakhir: ' + s.lastFileName;
        }

        if (!tuningDirty) {
          document.getElementById('threshRange').value = thresh.toFixed(3);
          document.getElementById('threshLabel').textContent = thresh.toFixed(3);
          const mins = Math.max(1, Math.round((s.stopDelayMs || 60000) / 60000));
          document.getElementById('delayRange').value = mins;
          document.getElementById('delayLabel').textContent = mins + ' mnt';
          document.getElementById('aeLockInput').checked = !!s.autoExposureLock;
        }
      } catch (e) {
        if (e.message !== 'PIN required') {
          document.getElementById('connMeta').textContent = 'Terputus dari perangkat';
        }
      }
    }

    function formatUptime(sec) {
      if (sec < 60) return sec + 'd';
      const m = Math.floor(sec / 60);
      const s = sec % 60;
      if (m < 60) return m + 'm ' + s + 'd';
      return Math.floor(m / 60) + 'j ' + (m % 60) + 'm';
    }

    function minutesToTime(mins) {
      const m = ((mins % 1440) + 1440) % 1440;
      return String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0');
    }

    async function loadSchedule() {
      try {
        const res = await apiFetch('/schedule');
        if (!res.ok) return;
        const j = await res.json();
        document.getElementById('scheduleEnabled').checked = !!j.enabled;
        document.getElementById('scheduleStart').value = minutesToTime(j.startMinutes || 0);
        document.getElementById('scheduleEnd').value = minutesToTime(j.endMinutes || 0);
        document.getElementById('scheduleBg').checked = !!j.backgroundOnly;
      } catch (_) {}
    }

    async function saveSchedule() {
      const enabled = document.getElementById('scheduleEnabled').checked ? 1 : 0;
      const start = document.getElementById('scheduleStart').value;
      const end = document.getElementById('scheduleEnd').value;
      const bg = document.getElementById('scheduleBg').checked ? 1 : 0;
      await actionPost('/schedule?enabled=' + enabled + '&start=' + encodeURIComponent(start) + '&end=' + encodeURIComponent(end) + '&bg=' + bg);
      loadSchedule();
    }

    ['threshRange', 'delayRange', 'aeLockInput'].forEach(id => {
      document.getElementById(id).addEventListener('change', () => { tuningDirty = true; });
    });

    async function saveTuning() {
      const threshold = document.getElementById('threshRange').value;
      const delayMs = Number(document.getElementById('delayRange').value) * 60000;
      const aeLock = document.getElementById('aeLockInput').checked ? 1 : 0;
      tuningDirty = false;
      await actionPost('/tuning?threshold=' + encodeURIComponent(threshold) + '&stopDelayMs=' + delayMs + '&aeLock=' + aeLock);
    }

    async function loadLogs() {
      try {
        const res = await apiFetch('/logs');
        if (!res.ok) return;
        const data = await res.json();
        const logs = (data.logs || []).slice().reverse().slice(0, 30);
        document.getElementById('logCountSub').textContent = logs.length + ' catatan terbaru';
        const container = document.getElementById('logsList');
        if (!logs.length) {
          container.innerHTML = '<div class="log-entry"><span>Belum ada aktivitas tercatat.</span></div>';
          return;
        }
        container.innerHTML = logs.map(line => {
          const low = line.toLowerCase();
          const cls = (low.includes('error') || low.includes('gagal')) ? 'err'
            : (low.includes('recording') ? 'rec' : (low.includes('monitoring') || low.includes('motion') ? 'ok' : ''));
          return '<div class="log-entry"><span class="log-dot ' + cls + '"></span><span>' + escapeHtml(line) + '</span></div>';
        }).join('');
      } catch (_) {}
    }

    function formatSize(bytes) {
      if (bytes < 1024) return bytes + ' B';
      if (bytes < 1048576) return (bytes / 1024).toFixed(1) + ' KB';
      return (bytes / 1048576).toFixed(2) + ' MB';
    }

    async function loadRecordings() {
      try {
        const res = await apiFetch('/recordings');
        if (!res.ok) return;
        const data = await res.json();
        const items = data.recordings || [];
        const list = document.getElementById('recordingsList');
        if (!items.length) {
          list.innerHTML = '<div class="list-item"><span class="list-item-meta">Belum ada file video tersimpan.</span></div>';
          return;
        }
        list.innerHTML = items.map(item => {
          const playUrl = withPin('/video?id=' + encodeURIComponent(item.id));
          const dlUrl = withPin('/video?id=' + encodeURIComponent(item.id) + '&download=1');
          const dateStr = new Date(item.modifiedMs).toLocaleString('id-ID');
          return '<div class="list-item">' +
            '<div style="min-width:0; flex:1;">' +
              '<div class="list-item-name">' + escapeHtml(item.name) + '</div>' +
              '<div class="list-item-meta">' + formatSize(item.sizeBytes) + ' · ' + escapeHtml(dateStr) + '</div>' +
            '</div>' +
            '<div style="display:flex; gap:6px; flex-shrink:0;">' +
              '<button class="btn btn-sm btn-indigo" onclick="openVideo(\'' + escapeJs(playUrl) + '\',\'' + escapeJs(item.name) + '\')">Putar</button>' +
              '<a class="btn btn-sm" style="text-decoration:none;" href="' + dlUrl + '" download>Unduh</a>' +
            '</div>' +
          '</div>';
        }).join('');
      } catch (_) {}
    }

    function openVideo(url, name) {
      document.getElementById('videoModalTitle').textContent = name;
      const player = document.getElementById('videoPlayer');
      player.src = url;
      document.getElementById('videoOverlay').classList.add('show');
    }

    function closeVideo() {
      const player = document.getElementById('videoPlayer');
      player.pause();
      player.removeAttribute('src');
      player.load();
      document.getElementById('videoOverlay').classList.remove('show');
    }

    async function refreshSnapshot(manual) {
      if (snapshotInFlight) return;
      snapshotInFlight = true;
      try {
        const res = await apiFetch('/snapshot?t=' + Date.now());
        const vp = document.getElementById('viewport');
        if (res.status === 204) {
          if (manual) showToast('Kamera belum menghasilkan frame snapshot');
          return;
        }
        if (!res.ok) return;
        const blob = await res.blob();
        const url = URL.createObjectURL(blob);
        const img = document.getElementById('snapshotImg');
        const old = img.dataset.blobUrl;
        img.src = url;
        img.dataset.blobUrl = url;
        if (old) URL.revokeObjectURL(old);
        vp.classList.add('has-frame');
        document.getElementById('snapshotMeta').textContent = 'Frame diperbarui ' + new Date().toLocaleTimeString('id-ID');
      } catch (_) {
      } finally {
        snapshotInFlight = false;
      }
    }

    function restartSnapshotLoop() {
      clearInterval(snapshotTimer);
      const ms = Number(document.getElementById('fpsSelect').value);
      if (ms > 0) {
        snapshotTimer = setInterval(() => refreshSnapshot(false), ms);
      }
    }
    document.getElementById('fpsSelect').addEventListener('change', restartSnapshotLoop);

    function escapeHtml(s) {
      return String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
    }
    function escapeJs(s) {
      return String(s).replace(/\\/g, '\\\\').replace(/'/g, "\\'");
    }

    async function refreshAll() {
      await loadStatus();
      loadSchedule();
      loadLogs();
      loadRecordings();
      refreshSnapshot(false);
    }

    refreshAll();
    restartSnapshotLoop();
    setInterval(loadStatus, 2500);
    setInterval(loadLogs, 5000);
    setInterval(loadRecordings, 15000);
  </script>
</body>
</html>
        """.trimIndent()
    }
}
