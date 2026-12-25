package dev.paperkeep.core.vault

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.Serializable

/** Argon2id. It is slow and needs a lot of memory on purpose, because so does every guess of somebody else. */
fun interface Argon2 {
    /** Makes a key of [KEY_BYTES] bytes from a password. */
    fun hash(password: ByteArray, salt: ByteArray, settings: Argon2Settings): ByteArray
}

/** [memory] is in KiB. [passes] are also called iterations, and [lanes] parallelism. */
@Serializable
data class Argon2Settings(val memory: Int, val passes: Int, val lanes: Int) {
    init {
        // The settings also come out of files. With too little of any the password would be easy to guess, and with too
        // much the phone would run out of memory.
        require(memory in LOWEST_MEMORY..HIGHEST_MEMORY && passes in LOWEST_PASSES..HIGHEST_PASSES && lanes in 1..HIGHEST_LANES) { "Argon2 settings out of range: $memory KiB, $passes, $lanes" }
    }

    companion object {
        /** What OWASP asks for at least: 19 MiB and 2 passes. */
        const val LOWEST_MEMORY = 19 * 1024
        const val LOWEST_PASSES = 2
        private const val HIGHEST_MEMORY = 256 * 1024
        private const val HIGHEST_PASSES = 100
        private const val HIGHEST_LANES = 16

        /** The second recommended option of RFC 9106: 64 MiB, 3 passes and 4 lanes. */
        val START = Argon2Settings(memory = 64 * 1024, passes = 3, lanes = 4)

        val LOWEST = Argon2Settings(LOWEST_MEMORY, LOWEST_PASSES, lanes = 1)

        private val TARGET = 500.milliseconds

        /** More would only make a backup slow to open on an older phone. */
        private const val MOST_PASSES = 16

        /**
         * Settings that take this phone about half a second. A fast phone takes more passes. A slow one takes fewer,
         * and then less memory, but never less than [LOWEST]. [time] says how long some settings take.
         */
        fun tuned(time: (Argon2Settings) -> Duration): Argon2Settings {
            val onePass = time(START) / START.passes
            val passes = (TARGET / onePass).toInt()
            if (passes >= LOWEST_PASSES) return START.copy(passes = passes.coerceAtMost(MOST_PASSES))
            val memory = START.memory * (TARGET / (onePass * LOWEST_PASSES))
            return START.copy(memory = memory.toInt().coerceAtLeast(LOWEST_MEMORY), passes = LOWEST_PASSES)
        }
    }
}
