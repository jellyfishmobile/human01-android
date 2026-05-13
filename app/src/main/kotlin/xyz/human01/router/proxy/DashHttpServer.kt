package xyz.human01.router.proxy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingDeque

/**
 * Minimal HTTP server that exposes:
 *  - GET /api/live    SSE stream of access events (event: access)
 *  - GET /api/status  JSON status
 *  - GET /api/test    JSON liveness probe
 *
 * The admin server consumes /api/live through the SSH reverse tunnel.
 */
class DashHttpServer(
    private val port: Int,
    private val pausedProvider: () -> Boolean,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private val subscribers = CopyOnWriteArrayList<Channel<AccessEvent>>()
    private val recent = LinkedBlockingDeque<AccessEvent>(200)

    fun start() {
        scope.launch {
            ProxyState.events.onEach { broadcast(it) }.collect()
        }
        scope.launch {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress("127.0.0.1", port))
                server = s
                while (isActive) {
                    val client = try { s.accept() } catch (_: Exception) { return@launch }
                    scope.launch { handle(client) }
                }
            } catch (_: Exception) { /* shutdown */ }
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        subscribers.forEach { it.close() }
        subscribers.clear()
        scope.cancel()
    }

    private fun broadcast(e: AccessEvent) {
        if (recent.size >= 200) recent.pollFirst()
        recent.offerLast(e)
        val dead = mutableListOf<Channel<AccessEvent>>()
        for (q in subscribers) {
            val ok = q.trySend(e).isSuccess
            if (!ok) dead += q
        }
        for (q in dead) subscribers.remove(q)
    }

    private suspend fun handle(socket: Socket) = withContext(Dispatchers.IO) {
        socket.use {
            val reader = BufferedReader(InputStreamReader(it.getInputStream()))
            val out = it.getOutputStream()
            val requestLine = reader.readLine() ?: return@withContext
            val parts = requestLine.split(" ")
            if (parts.size < 2) return@withContext
            val method = parts[0]
            val path = parts[1].substringBefore('?')
            // drain headers
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            if (method != "GET") {
                writeJson(out, 405, "{\"error\":\"GET only\"}")
                return@withContext
            }
            when (path) {
                "/api/live" -> sseLoop(out)
                "/api/status" -> writeJson(out, 200, JSONObject().apply {
                    put("socks", JSONObject().apply { put("paused", pausedProvider()) })
                    put("egress", JSONObject().apply { put("ok", false) })
                    put("access", JSONObject().apply { put("recent", recent.size) })
                    put("platform", "android")
                }.toString())
                "/api/test" -> writeJson(out, 200, "{\"ok\":true,\"ms\":0,\"via\":\"android-stub\"}")
                else -> writeJson(out, 404, "{\"error\":\"not found\"}")
            }
        }
    }

    private fun writeJson(out: OutputStream, status: Int, body: String) {
        val reason = when (status) { 200 -> "OK"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; else -> "OK" }
        val bytes = body.toByteArray()
        val head = "HTTP/1.1 $status $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray()); out.write(bytes); out.flush()
    }

    private suspend fun sseLoop(out: OutputStream) {
        val q = Channel<AccessEvent>(capacity = 100)
        subscribers += q
        try {
            val head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: keep-alive\r\nX-Accel-Buffering: no\r\n\r\n"
            out.write(head.toByteArray()); out.flush()
            // Backfill recent 40 like the python implementation
            recent.toList().takeLast(40).forEach { writeEvent(out, it) }
            q.consumeEach { writeEvent(out, it) }
        } catch (_: Exception) {
            // client disconnected
        } finally {
            subscribers.remove(q)
            q.close()
        }
    }

    private fun writeEvent(out: OutputStream, e: AccessEvent) {
        val data = e.toJson().toString()
        val payload = "event: access\ndata: $data\n\n"
        out.write(payload.toByteArray()); out.flush()
    }
}

private fun AccessEvent.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("phase", phase)
    put("ts", ts)
    user?.let { put("user", it) }
    srcIp?.let { put("src_ip", it) }
    srcPort?.let { put("src_port", it) }
    dstHost?.let { put("dst_host", it) }
    dstPort?.let { put("dst_port", it) }
    bytesUp?.let { put("bytes_up", it) }
    bytesDown?.let { put("bytes_down", it) }
    durationMs?.let { put("duration_ms", it) }
    error?.let { put("error", it) }
}
