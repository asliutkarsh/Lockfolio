package dev.paperkeep.core

/** What was filled in, the way it is saved: without empty lines, without spaces around anything, and with a title. */
fun Item.finished(): Item = tidied().let { if (it.title.isEmpty()) it.copy(title = it.defaultTitle) else it }

/** Whether something would be lost if this draft was thrown away. [saved] is the item as it was before, if there was one. */
fun Item.isWorthSaving(saved: Item?): Boolean {
    val draft = tidied()
    return if (saved != null) draft != saved.tidied().copy(updated = draft.updated)
    else listOf(draft.title, draft.person, draft.notes).any { it.isNotEmpty() } || listOf(draft.tags, draft.fields, draft.scans).any { it.isNotEmpty() }
}

private fun Item.tidied(): Item = copy(
    title = title.trim(),
    person = person.trim(),
    notes = notes.trim(),
    tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
    // Always in the order of the form, or two items with the same in them would not be equal.
    fields = form().filledIn(),
)
