package xyz.human01.router.data

import android.content.Context
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.util.encoders.Base64
import java.io.File
import java.security.SecureRandom

class KeyManager(context: Context) {
    private val dir = File(context.filesDir, "keys").apply { mkdirs() }
    private val privFile = File(dir, "ed25519")
    private val pubFile = File(dir, "ed25519.pub")

    fun privateKeyParams(): Ed25519PrivateKeyParameters {
        if (!privFile.exists()) generate()
        val priv = privFile.readBytes()
        return Ed25519PrivateKeyParameters(priv, 0)
    }

    fun openSshPublicKey(comment: String): String {
        if (!pubFile.exists()) generate()
        val pubRaw = pubFile.readBytes()
        // OpenSSH ed25519 wire format: string "ssh-ed25519" + string pubkey
        val out = java.io.ByteArrayOutputStream()
        fun writeStr(b: ByteArray) {
            out.write(intArrayOf((b.size shr 24) and 0xff, (b.size shr 16) and 0xff, (b.size shr 8) and 0xff, b.size and 0xff).map { it.toByte() }.toByteArray())
            out.write(b)
        }
        writeStr("ssh-ed25519".toByteArray())
        writeStr(pubRaw)
        val b64 = Base64.toBase64String(out.toByteArray())
        return "ssh-ed25519 $b64 $comment"
    }

    private fun generate() {
        val rnd = SecureRandom()
        val sk = Ed25519PrivateKeyParameters(rnd)
        val pk = sk.generatePublicKey()
        privFile.writeBytes(sk.encoded)
        pubFile.writeBytes(pk.encoded)
    }
}
