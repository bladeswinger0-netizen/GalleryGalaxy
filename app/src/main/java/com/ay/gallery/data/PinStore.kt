package com.ay.gallery.data

import android.content.Context
import android.util.Base64
import com.ay.gallery.core.PinCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom

/** Stores only salted PBKDF2 hashes of the hidden-folder PINs, plus the wrong-attempt counter. */
class PinStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("hidden_pin", Context.MODE_PRIVATE)
    private fun get(k: String): ByteArray? = p.getString(k, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
    private fun enc(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    val isSet: Boolean get() = p.contains("real")
    val waitMs: Long get() = (p.getLong("until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    suspend fun setReal(pin: String) = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.edit().clear().putString("salt", enc(salt)).putString("real", enc(PinCode.hash(pin, salt))).commit()
    }

    /** Returns false if [pin] is the same as the real PIN. */
    suspend fun setDecoy(pin: String): Boolean = withContext(Dispatchers.Default) {
        val salt = get("salt") ?: return@withContext false
        val hash = PinCode.hash(pin, salt)
        if (hash.contentEquals(get("real"))) return@withContext false
        p.edit().putString("decoy", enc(hash)).commit()
    }

    fun clear() {
        p.edit().clear().commit()
    }

    suspend fun check(pin: String): PinCode.Match = withContext(Dispatchers.Default) {
        val salt = get("salt")
        val real = get("real")
        if (salt == null || real == null || waitMs > 0) return@withContext PinCode.Match.WRONG
        val m = PinCode.match(pin, salt, real, get("decoy"))
        if (m == PinCode.Match.WRONG) {
            val fails = p.getInt("fails", 0) + 1
            p.edit().putInt("fails", fails).putLong("until", System.currentTimeMillis() + PinCode.lockoutMs(fails)).commit()
        } else {
            p.edit().remove("fails").remove("until").commit()
        }
        m
    }
}
