package xyz.human01.router

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.human01.router.data.Enrollment
import xyz.human01.router.data.EnrollmentStore
import xyz.human01.router.data.KeyManager
import xyz.human01.router.enrollment.EnrollmentClient
import xyz.human01.router.service.ProxyForegroundService
import xyz.human01.router.ui.ConsentScreen
import xyz.human01.router.ui.EnrollmentScreen
import xyz.human01.router.ui.StatusScreen
import xyz.human01.router.ui.theme.Human01Theme

class MainActivity : ComponentActivity() {

    private val deepLinkToken = MutableStateFlow<String?>(null)
    private lateinit var notifPermission: androidx.activity.result.ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
        handleIntent(intent)

        setContent {
            Human01Theme {
                val ctx = this
                val store = remember { EnrollmentStore(ctx) }
                val km = remember { KeyManager(ctx) }
                val client = remember { EnrollmentClient() }
                val scope = rememberCoroutineScope()

                var consented by remember { mutableStateOf(store.isConsented()) }
                var enrollment by remember { mutableStateOf(store.load()) }
                var enabled by remember { mutableStateOf(store.isEnabled()) }
                var enrollBusy by remember { mutableStateOf(false) }
                var enrollError by remember { mutableStateOf<String?>(null) }
                val pendingToken by deepLinkToken.collectAsState()

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                when {
                    !consented -> ConsentScreen(
                        onAccept = {
                            store.setConsented(true); consented = true
                        },
                        onDecline = { finish() },
                    )
                    enrollment == null -> EnrollmentScreen(
                        prefilledToken = pendingToken,
                        busy = enrollBusy,
                        lastError = enrollError,
                        onEnroll = { token ->
                            scope.launch {
                                enrollBusy = true; enrollError = null
                                try {
                                    val pubkey = km.openSshPublicKey("human01@${Build.MODEL.replace(' ', '_')}")
                                    val result = withContext(Dispatchers.IO) {
                                        client.register(token, pubkey, "android-${Build.MODEL}")
                                    }
                                    store.save(result)
                                    enrollment = result
                                    deepLinkToken.value = null
                                } catch (e: Exception) {
                                    enrollError = e.message ?: e.toString()
                                } finally {
                                    enrollBusy = false
                                }
                            }
                        },
                        onQrClick = {
                            Toast.makeText(ctx, "QR scan coming soon — paste token for now", Toast.LENGTH_SHORT).show()
                        },
                    )
                    else -> StatusScreen(
                        enrollment = enrollment!!,
                        enabled = enabled,
                        onToggle = { on ->
                            enabled = on
                            store.setEnabled(on)
                            if (on) ProxyForegroundService.start(ctx)
                            else ProxyForegroundService.stop(ctx)
                        },
                        onUnenroll = {
                            ProxyForegroundService.stop(ctx)
                            store.clear()
                            enrollment = null
                            consented = false
                            enabled = false
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        val token = when {
            data.scheme == "human01" && data.host == "enroll" -> data.getQueryParameter("token")
                ?: data.lastPathSegment
            data.host == "admin.human01.xyz" -> {
                // /enroll/<token>/...
                val segs = data.pathSegments
                if (segs.size >= 2 && segs[0] == "enroll") segs[1] else null
            }
            else -> null
        }
        if (!token.isNullOrBlank()) deepLinkToken.value = token
    }
}
