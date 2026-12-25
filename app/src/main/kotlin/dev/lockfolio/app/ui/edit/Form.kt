package dev.lockfolio.app.ui.edit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.core.CardNetwork
import dev.lockfolio.core.Field
import dev.lockfolio.core.Item
import dev.lockfolio.core.ItemType
import dev.lockfolio.core.Keys
import dev.lockfolio.core.finished
import dev.lockfolio.core.form
import java.io.IOException
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.time.toKotlinInstant

fun newItem(type: ItemType, now: ZonedDateTime): Item {
    val created = now.toInstant().toKotlinInstant()
    return Item(id = UUID.randomUUID().toString(), type = type, title = "", created = created, updated = created)
}

/**
 * What is on the screen while an item is filled in. Every change goes to the vault at once, where it is kept as a draft
 * until it is saved. The scans are only there, and not in [item].
 */
@Stable
class Form(private val vault: OpenVault, start: Item, hidden: Set<String>, private val onChange: () -> Unit) {
    var item by mutableStateOf(start.copy(fields = start.form(hidden)))
        private set

    /** A tag that is still being typed. */
    var tag by mutableStateOf("")
        private set
    private var isOver = false

    init {
        // Scans can only be added to a draft that is there.
        vault.keep(item)
    }

    fun change(change: Item.() -> Item) {
        // The keyboard may still have something to say after the last tap.
        if (isOver) return
        item = item.change()
        vault.keep(item)
        onChange()
    }

    fun setValue(index: Int, value: String) = change {
        val field = fields[index]
        val changed = fields.replacing(index, field.copy(value = value))
        copy(fields = if (type == ItemType.CARD && field.key == Keys.NUMBER) changed.withNetwork(before = field.value, now = value) else changed)
    }

    /** One of the owner's own fields. A new one goes to the end. */
    fun setField(index: Int, field: Field) = change { copy(fields = if (index < fields.size) fields.replacing(index, field) else fields + field) }

    fun removeField(index: Int) = change { copy(fields = fields.filterIndexed { i, _ -> i != index }) }

    /** A comma ends a tag, and begins the next one. */
    fun typeTag(text: String) {
        tag = text
        if (',' in text) addTag()
    }

    fun addTag(new: String = tag) {
        tag = ""
        val tags = new.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (tags.isNotEmpty()) change { copy(tags = (this.tags + tags).distinct()) }
    }

    suspend fun save() {
        addTag()
        finish { vault.save(item.finished()) }
    }

    suspend fun discard() = finish { vault.discard(item.id) }

    private suspend fun finish(end: suspend () -> Unit) {
        isOver = true
        try {
            end()
        } catch (e: IOException) {
            // It did not work, so the owner can go on typing.
            isOver = false
            throw e
        }
    }

    private companion object {
        fun List<Field>.replacing(index: Int, field: Field) = mapIndexed { i, old -> if (i == index) field else old }

        /** Fills in the network that follows from the number, unless the owner has written something else there. */
        fun List<Field>.withNetwork(before: String, now: String): List<Field> = map { field ->
            if (field.key == Keys.NETWORK && field.value == CardNetwork.of(before)?.title.orEmpty()) field.copy(value = CardNetwork.of(now)?.title.orEmpty()) else field
        }
    }
}
