package com.ay.gallery.core

import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN hashing and the wrong-attempt lockout schedule. Pure JVM code. */
object PinCode {
    fun valid(pin: String) = pin.length in 4..12 && pin.all { it in '0'..'9' }

    fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    enum class Match { REAL, DECOY, WRONG }

    fun match(pin: String, salt: ByteArray, real: ByteArray, decoy: ByteArray?): Match {
        val h = hash(pin, salt)
        val isReal = MessageDigest.isEqual(h, real)
        val isDecoy = decoy != null && MessageDigest.isEqual(h, decoy)
        return when {
            isReal -> Match.REAL
            isDecoy -> Match.DECOY
            else -> Match.WRONG
        }
    }

    /** How long to refuse new attempts after [failures] wrong PINs in a row. */
    fun lockoutMs(failures: Int): Long = when {
        failures < 5 -> 0L
        failures == 5 -> 30_000L
        failures == 6 -> 60_000L
        failures == 7 -> 5 * 60_000L
        failures == 8 -> 15 * 60_000L
        else -> 60 * 60_000L
    }
}
