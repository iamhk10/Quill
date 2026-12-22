package com.quill.app.data

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * What the lock screen needs to know right now. [enabled] is true when a secret code is set; [unlocked] is true
 * once the right code was typed in this session. Both are plain Compose state, so the UI reacts at once.
 */
object AppLockState {
    var enabled by mutableStateOf(false)
    var unlocked by mutableStateOf(false)

    /** Time (elapsedRealtime) when the app last went to the background; 0 = never. */
    @Volatile
    var leftAt: Long = 0L
}

/**
 * The secret code. It is 4 to 8 digits. The code itself is never stored: only a salted PBKDF2 hash is kept in the
 * app's private storage. A recovery key (shown once, when the code is set) can remove a forgotten code.
 * Too many wrong tries lock the keypad for a while, and the wait grows with every further mistake.
 */
object AppLock {
    const val MIN_LEN = 4
    const val MAX_LEN = 8

    private const val PREFS = "quill_lock"
    private const val ITERATIONS = 40_000
    private const val FREE_TRIES = 5
    private const val BASE_WAIT_MS = 30_000L
    private const val MAX_WAIT_MS = 10L * 60 * 1000
    private const val KEY_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun newSalt(): String {
        val b = ByteArray(16)
        SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.NO_WRAP)
    }

    private fun hash(salt: String, text: String): String {
        val spec = PBEKeySpec(text.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun same(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun normalizeKey(key: String): String = key.uppercase().filter { it.isLetterOrDigit() }

    /** Call once at start: reads from storage whether a code is set. */
    fun load(ctx: Context) {
        AppLockState.enabled = isEnabled(ctx)
        if (!AppLockState.enabled) AppLockState.unlocked = true
    }

    fun isEnabled(ctx: Context): Boolean = prefs(ctx).contains("hash")

    fun codeLength(ctx: Context): Int = prefs(ctx).getInt("len", 4).coerceIn(MIN_LEN, MAX_LEN)

    /** Sets (or changes) the code and returns a new recovery key like ABCD-EFGH-JKMN. The session stays unlocked. */
    fun setCode(ctx: Context, code: String): String {
        require(code.length in MIN_LEN..MAX_LEN && code.all { it.isDigit() })
        val rnd = SecureRandom()
        val key = (1..12).map { KEY_ALPHABET[rnd.nextInt(KEY_ALPHABET.length)] }.joinToString("")
        val salt = newSalt()
        val keySalt = newSalt()
        prefs(ctx).edit()
            .putString("salt", salt)
            .putString("hash", hash(salt, code))
            .putInt("len", code.length)
            .putString("rsalt", keySalt)
            .putString("rhash", hash(keySalt, key))
            .putInt("fails", 0)
            .putLong("until", 0L)
            .apply()
        AppLockState.enabled = true
        AppLockState.unlocked = true
        return key.chunked(4).joinToString("-")
    }

    /** Milliseconds the keypad is still locked after too many wrong tries (0 = free to try). */
    fun remainingLockMs(ctx: Context): Long = (prefs(ctx).getLong("until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    /** True when [code] is right. A wrong code counts as a failed try. */
    fun verify(ctx: Context, code: String): Boolean {
        if (remainingLockMs(ctx) > 0L) return false
        val p = prefs(ctx)
        val salt = p.getString("salt", null)
        val stored = p.getString("hash", null)
        if (salt == null || stored == null) return true
        if (same(hash(salt, code), stored)) {
            p.edit().putInt("fails", 0).putLong("until", 0L).apply()
            return true
        }
        val fails = p.getInt("fails", 0) + 1
        val edit = p.edit().putInt("fails", fails)
        if (fails >= FREE_TRIES) {
            val wait = (BASE_WAIT_MS shl (fails - FREE_TRIES).coerceAtMost(10)).coerceAtMost(MAX_WAIT_MS)
            edit.putLong("until", System.currentTimeMillis() + wait)
        }
        edit.apply()
        return false
    }

    /** Wrong tries left before the keypad locks for a while. */
    fun triesLeft(ctx: Context): Int = (FREE_TRIES - prefs(ctx).getInt("fails", 0)).coerceAtLeast(0)

    /** Removes the code when the recovery key is right. Returns true on success. */
    fun resetWithRecovery(ctx: Context, key: String): Boolean {
        val p = prefs(ctx)
        val salt = p.getString("rsalt", null) ?: return false
        val stored = p.getString("rhash", null) ?: return false
        if (!same(hash(salt, normalizeKey(key)), stored)) return false
        disable(ctx)
        return true
    }

    /** Turns the lock off and forgets everything about it. */
    fun disable(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        AppLockState.enabled = false
        AppLockState.unlocked = true
    }
}
