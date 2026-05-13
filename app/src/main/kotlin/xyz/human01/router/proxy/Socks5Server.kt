package xyz.human01.router.proxy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

/**
 * Minimal SOCKS5 server with RFC 1929 user/pass auth. Mirrors the Python
 * socks5.py from the bundle so server-side admin event parsing stays compatible.
 */
class Socks5Server(
    private val port: Int,
    private val users: Map<String, String>,
    private val onEvent: (AccessEvent) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private val nextId = AtomicLong(0)
    @Volatile var paused: Boolean = false

    fun start() {
        scope.launch {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress("127.0.0.1", port))
                server = s
                while (!Thread.currentThread().isInterrupted) {
                    val client = try { s.accept() } catch (e: IOException) { return@launch }
                    scope.launch { handle(client) }
                }
            } catch (e: Exception) {
                onEvent(AccessEvent(id = -1, phase = "server_error", ts = nowSec(), error = e.toString()))
            }
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        scope.cancel()
    }

    private suspend fun handle(client: Socket) = withContext(Dispatchers.IO) {
        val cid = nextId.incrementAndGet()
        val opened = nowSec()
        val srcIp = client.inetAddress?.hostAddress ?: "?"
        val srcPort = client.port
        var user = "anonymous"
        var dstHost = ""
        var dstPort = 0

        try {
            val cin = DataInputStream(client.getInputStream())
            val cout = DataOutputStream(client.getOutputStream())
            client.soTimeout = 30_000

            if (paused) {
                // Probe-friendly: only respond if client actually starts conversing
                val first = try { cin.read() } catch (_: IOException) { -1 }
                if (first >= 0) {
                    cout.write(byteArrayOf(0x05, 0xff.toByte()))
                    cout.flush()
                    onEvent(AccessEvent(cid, "paused_reject", opened, srcIp = srcIp, srcPort = srcPort))
                }
                return@withContext
            }

            // Greeting
            val ver = cin.readUnsignedByte()
            if (ver != 0x05) return@withContext
            val nMethods = cin.readUnsignedByte()
            val methods = ByteArray(nMethods); cin.readFully(methods)

            if (users.isNotEmpty()) {
                if (!methods.contains(0x02.toByte())) {
                    cout.write(byteArrayOf(0x05, 0xff.toByte())); cout.flush(); return@withContext
                }
                cout.write(byteArrayOf(0x05, 0x02)); cout.flush()
                val subVer = cin.readUnsignedByte() // should be 0x01
                if (subVer != 0x01) return@withContext
                val ulen = cin.readUnsignedByte()
                val uBytes = ByteArray(ulen); cin.readFully(uBytes)
                val plen = cin.readUnsignedByte()
                val pBytes = ByteArray(plen); cin.readFully(pBytes)
                user = String(uBytes)
                val pw = String(pBytes)
                if (users[user] != pw) {
                    cout.write(byteArrayOf(0x01, 0x01)); cout.flush()
                    onEvent(AccessEvent(cid, "auth_fail", nowSec(), user = user, srcIp = srcIp, srcPort = srcPort))
                    return@withContext
                }
                cout.write(byteArrayOf(0x01, 0x00)); cout.flush()
            } else {
                if (!methods.contains(0x00.toByte())) {
                    cout.write(byteArrayOf(0x05, 0xff.toByte())); cout.flush(); return@withContext
                }
                cout.write(byteArrayOf(0x05, 0x00)); cout.flush()
            }

            // Request
            val rVer = cin.readUnsignedByte(); val cmd = cin.readUnsignedByte()
            cin.readUnsignedByte() // RSV
            val atyp = cin.readUnsignedByte()
            if (rVer != 0x05 || cmd != 0x01) {
                cout.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); cout.flush()
                return@withContext
            }
            dstHost = when (atyp) {
                0x01 -> {
                    val b = ByteArray(4); cin.readFully(b)
                    b.joinToString(".") { (it.toInt() and 0xff).toString() }
                }
                0x03 -> {
                    val n = cin.readUnsignedByte()
                    val b = ByteArray(n); cin.readFully(b); String(b)
                }
                0x04 -> {
                    val b = ByteArray(16); cin.readFully(b)
                    InetAddress.getByAddress(b).hostAddress ?: "?"
                }
                else -> {
                    cout.write(byteArrayOf(0x05, 0x08, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); cout.flush()
                    return@withContext
                }
            }
            dstPort = cin.readUnsignedShort()

            onEvent(AccessEvent(cid, "connect", opened, user = user, srcIp = srcIp, srcPort = srcPort, dstHost = dstHost, dstPort = dstPort))

            val upstream = try {
                Socket().apply {
                    soTimeout = 30_000
                    connect(InetSocketAddress(dstHost, dstPort), 10_000)
                }
            } catch (e: Exception) {
                cout.write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); cout.flush()
                onEvent(AccessEvent(cid, "upstream_fail", nowSec(), user = user, dstHost = dstHost, dstPort = dstPort, error = e.toString()))
                return@withContext
            }

            cout.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); cout.flush()

            val up = AtomicLong(0); val down = AtomicLong(0)
            val j1 = scope.launch { pipe(client.getInputStream(), upstream.getOutputStream(), up) }
            val j2 = scope.launch { pipe(upstream.getInputStream(), client.getOutputStream(), down) }
            joinBoth(j1, j2)

            try { upstream.close() } catch (_: Exception) {}

            onEvent(AccessEvent(
                id = cid, phase = "closed", ts = nowSec(), user = user,
                dstHost = dstHost, dstPort = dstPort,
                bytesUp = up.get(), bytesDown = down.get(),
                durationMs = ((nowSec() - opened) * 1000).toLong(),
            ))
        } catch (_: IOException) {
            // peer hung up
        } catch (e: Exception) {
            onEvent(AccessEvent(cid, "error", nowSec(), user = user, error = "${e::class.simpleName}: ${e.message}"))
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private suspend fun joinBoth(a: Job, b: Job) {
        a.join(); b.join()
    }

    private suspend fun pipe(input: java.io.InputStream, output: java.io.OutputStream, counter: AtomicLong) = withContext(Dispatchers.IO) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                output.flush()
                counter.addAndGet(n.toLong())
            }
        } catch (_: IOException) { /* normal */ }
        try { output.flush() } catch (_: Exception) {}
    }

    private fun nowSec(): Double = System.currentTimeMillis() / 1000.0
}
