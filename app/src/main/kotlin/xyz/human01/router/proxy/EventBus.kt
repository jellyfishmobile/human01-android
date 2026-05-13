package xyz.human01.router.proxy

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class AccessEvent(
    val id: Long,
    val phase: String,
    val ts: Double,
    val user: String? = null,
    val srcIp: String? = null,
    val srcPort: Int? = null,
    val dstHost: String? = null,
    val dstPort: Int? = null,
    val bytesUp: Long? = null,
    val bytesDown: Long? = null,
    val durationMs: Long? = null,
    val error: String? = null,
)

data class TunnelStatus(
    val connected: Boolean = false,
    val attempts: Int = 0,
    val lastError: String? = null,
)

object ProxyState {
    private val _events = MutableSharedFlow<AccessEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<AccessEvent> = _events.asSharedFlow()

    private val _tunnel = MutableStateFlow(TunnelStatus())
    val tunnel: StateFlow<TunnelStatus> = _tunnel.asStateFlow()

    val totalBytesUp = AtomicLong(0)
    val totalBytesDown = AtomicLong(0)
    val totalSessions = AtomicLong(0)

    fun emit(e: AccessEvent) {
        _events.tryEmit(e)
        if (e.phase == "closed") {
            (e.bytesUp ?: 0L).let { totalBytesUp.addAndGet(it) }
            (e.bytesDown ?: 0L).let { totalBytesDown.addAndGet(it) }
            totalSessions.incrementAndGet()
        }
    }

    fun setTunnel(s: TunnelStatus) {
        _tunnel.value = s
    }

    fun reset() {
        totalBytesUp.set(0); totalBytesDown.set(0); totalSessions.set(0)
        _tunnel.value = TunnelStatus()
    }
}
