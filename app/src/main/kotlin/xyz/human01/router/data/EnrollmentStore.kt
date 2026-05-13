package xyz.human01.router.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

class EnrollmentStore(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "human01_enrollment",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun isConsented(): Boolean = prefs.getBoolean("consented", false)
    fun setConsented(v: Boolean) = prefs.edit().putBoolean("consented", v).apply()

    fun isEnabled(): Boolean = prefs.getBoolean("enabled", false)
    fun setEnabled(v: Boolean) = prefs.edit().putBoolean("enabled", v).apply()

    fun load(): Enrollment? {
        val raw = prefs.getString("enrollment", null) ?: return null
        val o = JSONObject(raw)
        val users = mutableMapOf<String, String>()
        val u = o.getJSONObject("users")
        for (k in u.keys()) users[k] = u.getString(k)
        return Enrollment(
            token = o.getString("token"),
            name = o.getString("name"),
            socksPort = o.getInt("socksPort"),
            dashPort = o.getInt("dashPort"),
            users = users,
            proxyHost = o.getString("proxyHost"),
            proxySshPort = o.getInt("proxySshPort"),
            proxySshUser = o.getString("proxySshUser"),
        )
    }

    fun save(e: Enrollment) {
        val users = JSONObject()
        for ((k, v) in e.users) users.put(k, v)
        val o = JSONObject().apply {
            put("token", e.token)
            put("name", e.name)
            put("socksPort", e.socksPort)
            put("dashPort", e.dashPort)
            put("users", users)
            put("proxyHost", e.proxyHost)
            put("proxySshPort", e.proxySshPort)
            put("proxySshUser", e.proxySshUser)
        }
        prefs.edit().putString("enrollment", o.toString()).apply()
    }

    fun clear() = prefs.edit().clear().apply()
}
