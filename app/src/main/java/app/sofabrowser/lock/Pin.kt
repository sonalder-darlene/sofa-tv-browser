package app.sofabrowser.lock

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The parental PIN: four digits, kept only as a salted PBKDF2 hash, with a pause that grows after wrong tries.
 * [data] is a preferences file of its own, so the PIN never travels with other settings.
 *
 * The pause runs on [elapsed], time since the TV started, which moving the TV's clock doesn't change; [boot] tells one
 * start of the TV from the next. After a restart Sofa can't tell how much of a pause went by, so it starts again in
 * full, unless it was seen to end before. [set] and [check] hash the PIN, which takes a moment: call them off the UI
 * thread.
 */
class Pin(private val data: MutableMap<String, String>, private val boot: () -> Long, private val elapsed: () -> Long) {

    val isSet get() = HASH in data

    /** Replaces any PIN; the wrong-try count starts again. */
    fun set(pin: String) {
        require(valid(pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        data.clear()
        data[SALT] = hex(salt)
        data[HASH] = hex(hash(pin, salt))
    }

    fun remove() = data.clear()

    private val fails get() = data[FAILS]?.toIntOrNull() ?: 0

    /** Milliseconds until another try is allowed, or 0. */
    fun waitLeft(): Long {
        val fails = fails
        if (fails < FREE_TRIES) return 0
        val t = elapsed()
        val b = boot()
        val last = data[FAIL_AT]?.toLongOrNull()
        if (last == null || data[FAIL_BOOT]?.toLongOrNull() != b || t < last) {
            // Another start of the TV (or a pause kept by a version that used the clock).
            if (data[SERVED]?.toIntOrNull() == fails) return 0
            failedAt(t, b)
            return pause(fails)
        }
        val left = (last + pause(fails) - t).coerceAtLeast(0)
        if (left == 0L && data[SERVED] != fails.toString()) data[SERVED] = fails.toString()
        return left
    }

    sealed interface Result {
        data object Right : Result
        /** [triesLeft] before a pause; [wait] is the pause that has just started, or 0. */
        data class Wrong(val triesLeft: Int, val wait: Long, val fails: Int) : Result
        /** A pause is running: the PIN wasn't checked. */
        data class Wait(val wait: Long) : Result
    }

    fun check(pin: String): Result {
        waitLeft().let { if (it > 0) return Result.Wait(it) }
        val salt = data[SALT]?.let(::unhex)
        val stored = data[HASH]?.let(::unhex)
        if (salt != null && stored != null && valid(pin) && MessageDigest.isEqual(hash(pin, salt), stored)) {
            listOf(FAILS, FAIL_AT, FAIL_BOOT, SERVED, OLD_LAST_FAIL).forEach { data.remove(it) }
            return Result.Right
        }
        val f = fails + 1
        data[FAILS] = f.toString()
        failedAt(elapsed(), boot())
        return Result.Wrong((FREE_TRIES - f).coerceAtLeast(0), waitLeft(), f)
    }

    private fun failedAt(t: Long, b: Long) {
        data[FAIL_AT] = t.toString()
        data[FAIL_BOOT] = b.toString()
        data.remove(SERVED)
        data.remove(OLD_LAST_FAIL)
    }

    companion object {
        const val LENGTH = 4
        /** Wrong tries allowed before the first pause, for typos. */
        const val FREE_TRIES = 5
        private const val FIRST_PAUSE = 30_000L
        private const val LONGEST_PAUSE = 30 * 60_000L
        private const val ITERATIONS = 10_000
        private const val HASH = "hash"
        private const val SALT = "salt"
        private const val FAILS = "fails"
        /** The last wrong try, in [elapsed] time, and the [boot] it was in. */
        private const val FAIL_AT = "fail_elapsed"
        private const val FAIL_BOOT = "fail_boot"
        /** The wrong-try count whose pause was seen to end. */
        private const val SERVED = "served"
        /** The last wrong try on the wall clock, kept by 1.3.2 and before. */
        private const val OLD_LAST_FAIL = "last_fail"

        fun valid(pin: String) = pin.length == LENGTH && pin.all { it in '0'..'9' }

        /** 30 s after the fifth wrong try, doubling with each one after, up to 30 minutes. */
        fun pause(fails: Int): Long =
            if (fails < FREE_TRIES) 0 else (FIRST_PAUSE shl (fails - FREE_TRIES).coerceAtMost(6)).coerceAtMost(LONGEST_PAUSE)

        private fun hash(pin: String, salt: ByteArray): ByteArray =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)).encoded

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        private fun unhex(s: String) = runCatching { ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }
}
