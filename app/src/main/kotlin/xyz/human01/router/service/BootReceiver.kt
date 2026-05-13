package xyz.human01.router.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import xyz.human01.router.data.EnrollmentStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = EnrollmentStore(context)
        if (store.isConsented() && store.isEnabled() && store.load() != null) {
            ProxyForegroundService.start(context)
        }
    }
}
