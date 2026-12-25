package dev.lockfolio.core

import dev.lockfolio.core.vault.Argon2
import dev.lockfolio.core.vault.KEY_BYTES
import kotlin.time.Instant
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/** The phone uses the C code of Argon2, which does not run here. This is another implementation of the same thing. */
val javaArgon2 = Argon2 { password, salt, settings ->
    val generator = Argon2BytesGenerator()
    generator.init(
        Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt).withMemoryAsKB(settings.memory).withIterations(settings.passes).withParallelism(settings.lanes).build(),
    )
    ByteArray(KEY_BYTES).also { generator.generateBytes(password, it) }
}

private val NEW_YEAR = Instant.parse("2026-01-01T00:00:00Z")

fun item(type: ItemType, title: String, vararg values: Pair<String, String>, change: Item.() -> Item = { this }): Item {
    val fields = values.map { (key, value) -> type.template.slots.first { it.key == key }.empty.copy(value = value) }
    return Item(id = "id-of-$title", type = type, title = title, fields = fields, created = NEW_YEAR, updated = NEW_YEAR).change()
}
