package dev.paperkeep.core.vault

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * Five wrong passwords are a bad day. After that every further one makes the next attempt wait longer, up to an hour.
 * Nothing is ever deleted, as that would hurt the owner more than a thief.
 */
fun waitAfter(wrongPasswords: Int): Duration {
    if (wrongPasswords < 5) return Duration.ZERO
    return (30.seconds * (1 shl (wrongPasswords - 5).coerceAtMost(10))).coerceAtMost(1.hours)
}
