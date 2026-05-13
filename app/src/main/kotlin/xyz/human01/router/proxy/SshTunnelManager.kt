package xyz.human01.router.proxy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.connection.channel.forwarded.RemotePortForwarder
import net.schmizz.sshj.connection.channel.forwarded.SocketForwardingConnectListener
import net.schmizz.sshj.transport.verification.PromiscuousVerifier
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import java.net.InetSocketAddress
import java.security.PrivateKey
import java.security.PublicKey

/**
 * Maintains a persistent SSH connection to the proxy gateway and binds
 * two remote -> local forwards (SOCKS5 + dashboard SSE). Reconnects with
 * exponential backoff on failure, mirroring autossh behavior.
 */
class SshTunnelManager(
    private val host: String,
    private val sshPort: Int,
    private val user: String,
    private val ed25519Seed: ByteArray,
    private val remoteSocksPort: Int,
    private val remoteDashPort: Int,
    private val localSocksPort: Int = 1080,
    private val localDashPort: Int = 9000,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var current: SSHClient? = null
    @Volatile private var loopJob: Job? = null

    fun start() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch { runLoop() }
    }

    fun stop() {
        try { current?.disconnect() } catch (_: Exception) {}
        scope.cancel()
        ProxyState.setTunnel(TunnelStatus(connected = false))
    }

    private suspend fun runLoop() {
        var attempts = 0
        while (scope.isActive) {
            attempts++
            ProxyState.setTunnel(TunnelStatus(connected = false, attempts = attempts))
            val ok = runCatching { connectAndServe() }
            val err = ok.exceptionOrNull()?.let { "${it::class.simpleName}: ${it.message}" }
            ProxyState.setTunnel(TunnelStatus(connected = false, attempts = attempts, lastError = err))
            val backoff = (2_000L shl (attempts - 1).coerceAtMost(4)).coerceAtMost(30_000L)
            delay(backoff)
        }
    }

    private fun connectAndServe() {
        val ssh = SSHClient()
        ssh.addHostKeyVerifier(PromiscuousVerifier())
        ssh.connectTimeout = 15_000
        ssh.timeout = 30_000
        ssh.connect(host, sshPort)
        try {
            ssh.connection.keepAlive.keepAliveInterval = 30
            ssh.authPublickey(user, Ed25519KeyProvider(ed25519Seed))

            val forwarder = ssh.remotePortForwarder
            val socksForward = forwarder.bind(
                RemotePortForwarder.Forward("127.0.0.1", remoteSocksPort),
                SocketForwardingConnectListener(InetSocketAddress("127.0.0.1", localSocksPort)),
            )
            val dashForward = forwarder.bind(
                RemotePortForwarder.Forward("127.0.0.1", remoteDashPort),
                SocketForwardingConnectListener(InetSocketAddress("127.0.0.1", localDashPort)),
            )

            current = ssh
            ProxyState.setTunnel(TunnelStatus(connected = true))
            // Block here until the connection drops
            ssh.transport.join()

            // Best-effort unbind on exit
            try { forwarder.cancel(socksForward) } catch (_: Exception) {}
            try { forwarder.cancel(dashForward) } catch (_: Exception) {}
        } finally {
            try { ssh.disconnect() } catch (_: Exception) {}
            current = null
        }
    }
}

private class Ed25519KeyProvider(seed: ByteArray) : KeyProvider {
    private val pub: PublicKey
    private val priv: PrivateKey
    init {
        require(seed.size == 32) { "ed25519 seed must be 32 bytes (got ${seed.size})" }
        val curve = EdDSANamedCurveTable.getByName("Ed25519")
        val privSpec = EdDSAPrivateKeySpec(seed, curve)
        priv = EdDSAPrivateKey(privSpec)
        pub = EdDSAPublicKey(EdDSAPublicKeySpec(privSpec.a, curve))
    }
    override fun getType() = KeyType.ED25519
    override fun getPublic() = pub
    override fun getPrivate() = priv
}
