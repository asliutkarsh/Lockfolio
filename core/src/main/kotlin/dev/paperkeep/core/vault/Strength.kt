package dev.paperkeep.core.vault

import com.nulabinc.zxcvbn.Zxcvbn

/** How well a master password holds up against somebody who copied the phone and has a lot of time. */
enum class Strength(val title: String) {
    TOO_SHORT("Too short"),
    WEAK("Weak"),
    FAIR("Fair"),
    GOOD("Good"),
    STRONG("Strong"),
    ;

    companion object {
        const val SHORTEST = 8

        /** It counts how many guesses a password takes, so `Passw0rd!` is weak whatever signs are in it. */
        private val meter by lazy { Zxcvbn() }

        fun of(password: CharSequence): Strength {
            if (password.length < SHORTEST) return TOO_SHORT
            // The time it takes grows quickly with the length, and what is this long is strong anyway unless it repeats itself.
            return when (meter.measure(password.take(64)).score) {
                0, 1 -> WEAK
                2 -> FAIR
                3 -> GOOD
                else -> STRONG
            }
        }
    }
}
