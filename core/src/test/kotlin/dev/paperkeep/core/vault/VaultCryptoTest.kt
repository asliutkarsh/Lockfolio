package dev.paperkeep.core.vault

import dev.paperkeep.core.javaArgon2
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultCryptoTest {
    private val quick = Argon2Settings.LOWEST

    @Test fun `the other implementation of Argon2 is really Argon2id`() {
        // From the tests of the reference implementation. The phone has to come to the same, see NativeTest.
        val hash = javaArgon2.hash("password".toByteArray(), "somesalt".toByteArray(), Argon2Settings(memory = 65536, passes = 2, lanes = 1))
        assertEquals("09316115d5cf24ed5a15a31a3ba326e5cf32edc24702987c02b6566f61913cf7", hash.toHexString())
    }

    @Test fun `the master password opens the vault key, and no other does`() {
        val vaultKey = randomBytes()
        val lock = PasswordLock.make(vaultKey, Password("correct horse"), quick, javaArgon2)
        val stored = Json.decodeFromString<PasswordLock>(Json.encodeToString(lock))
        assertArrayEquals(vaultKey, stored.open(Password("correct horse"), javaArgon2))
        assertNull(stored.open(Password("correct horsf"), javaArgon2))
        assertNull(stored.open(Password(""), javaArgon2))
    }

    @Test fun `two vaults with the same password have nothing in common`() {
        val key = randomBytes()
        val (a, b) = List(2) { PasswordLock.make(key, Password("same password"), quick, javaArgon2) }
        assertFalse(a.salt.contentEquals(b.salt))
        assertFalse(a.key.contentEquals(b.key))
    }

    @Test fun `a password is the same however a keyboard puts its accents together`() {
        val lock = PasswordLock.make(randomBytes(), Password("caf\u00e9 au lait"), quick, javaArgon2)
        assertNotNull(lock.open(Password("cafe\u0301 au lait"), javaArgon2))
        assertNull(lock.open(Password("cafe au lait"), javaArgon2))
    }

    @Test fun `a closed password is gone from memory, and so is what was lent out`() {
        val password = Password("secret word")
        assertTrue(password matches "secret word")
        assertFalse(password matches "secret wordy")
        lateinit var lent: ByteArray
        password.asBytes { lent = it; assertEquals("secret word", it.decodeToString()) }
        assertTrue(lent.all { it == 0.toByte() })
        password.close()
        password.asBytes { assertEquals("\u0000".repeat(11), it.decodeToString()) }
    }

    @Test fun `what is sealed opens only with its key, for its purpose, and unchanged`() {
        val key = randomBytes()
        val sealed = Sealer.seal(key, "secret".toByteArray(), "a")
        assertEquals("secret", Sealer.open(key, sealed, "a")!!.decodeToString())
        assertNull(Sealer.open(key, sealed, "b"))
        assertNull(Sealer.open(randomBytes(), sealed, "a"))
        sealed.indices.forEach { i -> assertNull("Byte $i", Sealer.open(key, sealed.copyOf().also { it[i] = (it[i] + 1).toByte() }, "a")) }
        assertNull(Sealer.open(key, sealed.copyOf(5), "a"))
        assertNull(Sealer.open(key, ByteArray(0), "a"))
    }

    @Test fun `settings below the minimum or beyond any phone are refused`() {
        val good = """{"memory":19456,"passes":2,"lanes":1}"""
        assertEquals(quick, Json.decodeFromString<Argon2Settings>(good))
        listOf("19456" to "19455", "19456" to "4194304", "2" to "1", "2" to "100000", "\"lanes\":1" to "\"lanes\":0", "\"lanes\":1" to "\"lanes\":99").forEach { (from, to) ->
            assertThrows(to, IllegalArgumentException::class.java) { val _ = Json.decodeFromString<Argon2Settings>(good.replaceFirst(from, to)) }
        }
    }

    @Test fun `unlocking takes about half a second on a fast and on a slow phone`() {
        /** A phone that needs this long for one pass over 64 MiB. */
        fun tuned(onePass: Duration) = Argon2Settings.tuned { onePass * it.passes * (it.memory / 65536.0) }
        fun time(onePass: Duration) = tuned(onePass).let { onePass * it.passes * (it.memory / 65536.0) }
        assertEquals(Argon2Settings.START.copy(passes = 3), tuned(160.milliseconds))
        assertEquals(Argon2Settings.START.copy(passes = 10), tuned(50.milliseconds))
        assertEquals("Not without end", 16, tuned(1.milliseconds).passes)
        assertEquals(2, tuned(250.milliseconds).passes)
        assertEquals("Less memory only when fewer passes are not enough", Argon2Settings.START.copy(passes = 2, memory = 32768), tuned(500.milliseconds))
        assertEquals("Never below the minimum", Argon2Settings.START.copy(passes = 2, memory = 19456), tuned(5.seconds))
        listOf(35, 60, 90, 150, 200, 300, 600).map { it.milliseconds }.forEach { assertTrue("$it", time(it) in 330.milliseconds..500.milliseconds) }
    }

    @Test fun `wrong passwords cost more and more time, and never everything`() {
        assertEquals(List(5) { Duration.ZERO }, (0..4).map(::waitAfter))
        assertEquals(listOf(30.seconds, 1.minutes, 2.minutes, 4.minutes, 8.minutes, 16.minutes, 32.minutes, 1.hours, 1.hours), (5..13).map(::waitAfter))
        assertEquals(1.hours, waitAfter(Int.MAX_VALUE))
    }

    @Test fun `the meter is not fooled by signs and capitals`() {
        assertEquals(Strength.TOO_SHORT, Strength.of("x9\$Qz1"))
        assertEquals(Strength.WEAK, Strength.of("Passw0rd!"))
        assertEquals(Strength.WEAK, Strength.of("12345678"))
        assertTrue(Strength.of("a".repeat(5000)) <= Strength.FAIR)
        assertEquals(Strength.STRONG, Strength.of("violet kettle marches north"))
    }

    // Files

    private fun FileCipher.encrypt(bytes: ByteArray) = ByteArrayOutputStream().also { out -> encrypting(out).use { it.write(bytes) } }.toByteArray()
    private fun FileCipher.decrypt(bytes: ByteArray) = decrypting(ByteArrayInputStream(bytes)).use { it.readBytes() }

    @Test fun `files of any size come back as they were`() {
        val key = randomBytes()
        listOf(0, 1, 1000, 1_048_536, 1_048_576, 3_500_000).forEach { size ->
            val file = Random(size).nextBytes(size)
            val encrypted = FileCipher(key, "a".toByteArray()).encrypt(file)
            assertArrayEquals("$size bytes", file, FileCipher(key, "a".toByteArray()).decrypt(encrypted))
        }
    }

    @Test fun `a file that was changed, cut short, swapped or opened with another key is refused`() {
        val key = randomBytes()
        val cipher = FileCipher(key, "scan 1".toByteArray())
        val encrypted = cipher.encrypt(Random(1).nextBytes(2_500_000))
        fun refuses(what: String, cipher: FileCipher, bytes: ByteArray) = assertThrows(what, IOException::class.java) { cipher.decrypt(bytes) }
        listOf(0, 20, 100, 1_500_000, encrypted.lastIndex).forEach { i -> refuses("Byte $i", cipher, encrypted.copyOf().also { it[i] = (it[i] + 1).toByte() }) }
        listOf(0, 10, 1_048_576, 2_097_152, encrypted.size - 1).forEach { refuses("$it bytes", cipher, encrypted.copyOf(it)) }
        refuses("Another key", FileCipher(randomBytes(), "scan 1".toByteArray()), encrypted)
        refuses("Another scan", FileCipher(key, "scan 2".toByteArray()), encrypted)
    }

    @Test fun `a file can be read from the middle`() {
        val cipher = FileCipher(randomBytes(), "a".toByteArray())
        val file = Random(1).nextBytes(2_500_000)
        val path = Files.createTempFile("scan", null)
        try {
            Files.write(path, cipher.encrypt(file))
            Files.newByteChannel(path).use { raw ->
                val channel: SeekableByteChannel = cipher.decrypting(raw)
                assertEquals(file.size.toLong(), channel.size())
                listOf(2_400_000, 0, 1_048_500).forEach { from ->
                    val part = ByteBuffer.allocate(300)
                    channel.position(from.toLong())
                    while (part.hasRemaining() && channel.read(part) >= 0) continue
                    assertArrayEquals(file.copyOfRange(from, from + 300), part.array())
                }
            }
        } finally {
            Files.delete(path)
        }
    }
}
