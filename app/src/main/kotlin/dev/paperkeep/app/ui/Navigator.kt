package dev.paperkeep.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

enum class Place { HOME, LIST, ITEM, EDIT, SCANS, SETTINGS, PASSWORD, BACKUP, RESTORE, EXPORT, LICENCES }

/** Where the owner is. [id] is the item, and [scan] the scan that was tapped. Android stores this, so there is nothing in it but random ids. */
data class Screen(val place: Place, val id: String = "", val scan: String = "")

/** The screens that lie on top of each other. This outlives locking, so that the owner comes back to where they were. */
class Navigator(stack: List<Screen> = listOf(Screen(Place.HOME))) {
    var stack by mutableStateOf(stack)
        private set
    val screen get() = stack.last()

    fun open(screen: Screen) {
        // Two quick taps are still one.
        if (screen != this.screen) stack = stack + screen
    }

    fun back() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    /** Leaves only the home screen, with this one on top of it. */
    fun restart(screen: Screen? = null) {
        stack = listOfNotNull(Screen(Place.HOME), screen)
    }

    /** Puts another screen in the place of this one. */
    fun replace(screen: Screen) {
        stack = stack.dropLast(1) + screen
    }

    /** Leaves out whatever shows an item that is gone. */
    fun leave(id: String) {
        stack = stack.filter { it.id != id }
    }

    companion object {
        val Saver = listSaver<Navigator, String>(
            save = { navigator -> navigator.stack.flatMap { listOf(it.place.name, it.id, it.scan) } },
            restore = { saved -> Navigator(saved.chunked(3) { (place, id, scan) -> Screen(Place.valueOf(place), id, scan) }) },
        )
    }
}
