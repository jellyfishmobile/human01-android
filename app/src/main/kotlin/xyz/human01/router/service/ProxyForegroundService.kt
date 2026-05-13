package xyz.human01.router.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import xyz.human01.router.App
import xyz.human01.router.MainActivity
import xyz.human01.router.R
import xyz.human01.router.data.EnrollmentStore
import xyz.human01.router.data.KeyManager
import xyz.human01.router.proxy.DashHttpServer
import xyz.human01.router.proxy.ProxyState
import xyz.human01.router.proxy.Socks5Server
import xyz.human01.router.proxy.SshTunnelManager

class ProxyForegroundService : Service() {

    private var socks: Socks5Server? = null
    private var dash: DashHttpServer? = null
    private var tunnel: SshTunnelManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopAll(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        }
        startForeground(NOTIF_ID, buildNotification(running = true))
        startAll()
        return START_STICKY
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }

    private fun startAll() {
        val store = EnrollmentStore(this)
        val e = store.load() ?: run { stopSelf(); return }

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "human01:proxy").apply {
            setReferenceCounted(false)
            acquire()
        }

        ProxyState.reset()

        val s = Socks5Server(port = LOCAL_SOCKS_PORT, users = e.users, onEvent = ProxyState::emit)
        s.start()
        socks = s

        val d = DashHttpServer(port = LOCAL_DASH_PORT, pausedProvider = { socks?.paused == true })
        d.start()
        dash = d

        val km = KeyManager(this)
        val seed = km.privateKeyParams().encoded
        val t = SshTunnelManager(
            host = e.proxyHost,
            sshPort = e.proxySshPort,
            user = e.proxySshUser,
            ed25519Seed = seed,
            remoteSocksPort = e.socksPort,
            remoteDashPort = e.dashPort,
            localSocksPort = LOCAL_SOCKS_PORT,
            localDashPort = LOCAL_DASH_PORT,
        )
        t.start()
        tunnel = t
    }

    private fun stopAll() {
        try { tunnel?.stop() } catch (_: Exception) {}
        try { dash?.stop() } catch (_: Exception) {}
        try { socks?.stop() } catch (_: Exception) {}
        tunnel = null; dash = null; socks = null
        try { wakeLock?.release() } catch (_: Exception) {}
        wakeLock = null
    }

    private fun buildNotification(running: Boolean): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, ProxyForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (running) getString(R.string.service_running) else getString(R.string.service_paused)
        return NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "xyz.human01.router.STOP"
        const val NOTIF_ID = 0x1701
        const val LOCAL_SOCKS_PORT = 1080
        const val LOCAL_DASH_PORT = 9000

        fun start(context: Context) {
            val i = Intent(context, ProxyForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ProxyForegroundService::class.java).setAction(ACTION_STOP))
        }
    }
}

@Suppress("unused")
private val unusedServiceInfo = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
