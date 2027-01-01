package life.os.mobile.protection

import android.content.Context
import android.util.Base64
import life.os.mobile.core.security.SecretStore
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Local password required before a search term or app limit can be removed. */
object LimitLock {
    private const val KEY = "amax_limit_lock"
    private const val ITERATIONS = 120_000
    @Volatile var override: String? = null

    fun isSet(context: Context): Boolean = stored(context) != null

    fun set(context: Context, password: String): String? {
        val clean = password.trim()
        if (clean.length < 4) return "Use at least 4 characters."
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val packed = encode(salt) + ":" + encode(hash(clean, salt))
        override = packed
        runCatching { SecretStore(context.applicationContext).put(KEY, packed) }
        return null
    }

    fun check(context: Context, password: String): Boolean {
        val packed = stored(context) ?: return false
        val salt = decode(packed.substringBefore(':')) ?: return false
        val expected = decode(packed.substringAfter(':', "")) ?: return false
        return hash(password.trim(), salt).contentEquals(expected)
    }

    fun change(context: Context, current: String, next: String): String? {
        if (!check(context, current)) return "That password is wrong."
        return set(context, next)
    }

    fun clear(context: Context) {
        override = null
        runCatching { SecretStore(context.applicationContext).delete(KEY) }
    }

    private fun stored(context: Context): String? {
        override?.let { return it }
        return runCatching { SecretStore(context.applicationContext).get(KEY) }.getOrNull()?.takeIf { ':' in it }
    }

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String) = runCatching { Base64.decode(text, Base64.NO_WRAP) }.getOrNull()
}
