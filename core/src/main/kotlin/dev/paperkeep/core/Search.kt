package dev.paperkeep.core

import java.text.Normalizer

/** Finds items by their title, person, tags, notes and what is in their fields. */
class Search(query: String) {
    private val words = query.simplified().split(' ').filter { it.isNotEmpty() }
    val isBlank get() = words.isEmpty()

    /** Every word has to be somewhere in an item. Those with all of them in the title come first. */
    fun of(items: List<Item>): List<Item> {
        if (isBlank) return items
        return items.filter { item -> words.all { it in item.haystack } }.sortedBy { item -> if (words.all { it in item.title.simplified() }) 0 else 1 }
    }

    private val Item.haystack: String
        get() = buildList {
            add(title)
            add(person)
            addAll(tags)
            add(notes)
            fields.forEach { field ->
                add(field.value)
                // 1234-5678 is also found as 12345678, however it was typed.
                if (field.value.any(Char::isDigit)) add(field.value.filter(Char::isLetterOrDigit))
            }
        }.joinToString("\n").simplified()

    private companion object {
        private val ACCENTS = Regex("[\\u0300-\\u036f]+")

        /** Without capitals and accents, so that "cafe" finds "Café". */
        fun String.simplified() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().replace(Regex("[ \\t\\u00a0]+"), " ")
    }
}
