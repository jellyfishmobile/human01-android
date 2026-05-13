package xyz.human01.router.enrollment

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import xyz.human01.router.BuildConfig
import xyz.human01.router.data.Enrollment
import java.util.concurrent.TimeUnit

class EnrollmentClient(
    private val adminBaseUrl: String = BuildConfig.ADMIN_BASE_URL,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * POST /enroll/<token>/register with {pubkey, hostname, os} → returns
     * server-assigned ports + per-device SOCKS5 users.
     */
    fun register(token: String, opensshPublicKey: String, hostname: String): Enrollment {
        val body = JSONObject().apply {
            put("pubkey", opensshPublicKey)
            put("hostname", hostname)
            put("os", "android")
        }.toString()
        val req = Request.Builder()
            .url("$adminBaseUrl/enroll/$token/register")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("register failed: HTTP ${resp.code} — $text")
            val o = JSONObject(text)
            val err = o.optString("error", "")
            if (err.isNotEmpty()) error("register error: $err")
            val users = mutableMapOf<String, String>()
            val u = o.getJSONObject("users")
            for (k in u.keys()) users[k] = u.getString(k)
            return Enrollment(
                token = token,
                name = o.optString("name", "android-?"),
                socksPort = o.getInt("socks_port"),
                dashPort = o.getInt("dash_port"),
                users = users,
                proxyHost = BuildConfig.PROXY_HOST,
                proxySshPort = BuildConfig.PROXY_SSH_PORT,
                proxySshUser = BuildConfig.PROXY_SSH_USER,
            )
        }
    }
}
