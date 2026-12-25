package dev.lockfolio.core

import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What an item is. The names in quotes are inside databases and backups by now, so they never change. */
@Serializable
enum class ItemType(val title: String, val plural: String) {
    @SerialName("identity") IDENTITY("Identity document", "Identity documents"),
    @SerialName("card") CARD("Payment card", "Payment cards"),
    @SerialName("bank") BANK("Bank account", "Bank accounts"),
    @SerialName("insurance") INSURANCE("Insurance policy", "Insurance policies"),
    @SerialName("vehicle") VEHICLE("Vehicle", "Vehicles"),
    @SerialName("warranty") WARRANTY("Warranty or receipt", "Warranties and receipts"),
    @SerialName("note") NOTE("Secure note", "Secure notes"),
    @SerialName("custom") CUSTOM("Something else", "Everything else"),
}

/** How a value is written down. */
@Serializable
enum class FieldType {
    @SerialName("text") TEXT,
    @SerialName("number") NUMBER,
    @SerialName("phone") PHONE,

    /** `2027-03-14` */
    @SerialName("date") DATE,

    /** `2027-03`, as it is printed on cards. */
    @SerialName("month") MONTH,

    /** A length of time, as an ISO 8601 period: `P2Y` or `P18M`. */
    @SerialName("period") PERIOD,
}

/**
 * One line of an item. It carries everything there is to know about itself, so that a backup can be read without the
 * templates of the app. [key] says which field of a template this is. The owner's own fields have none.
 */
@Serializable
data class Field(
    val key: String? = null,
    val label: String,
    val type: FieldType = FieldType.TEXT,
    val value: String = "",
    /** Hidden until it is tapped. */
    val secret: Boolean = false,
    /** Whether the owner wants to be reminded before this date. */
    val due: Boolean = false,
)

/** A picture or a PDF that belongs to an item. What is in it is stored elsewhere, encrypted with a key of its own. */
@Serializable
data class Scan(val id: String, val name: String, val mime: String, val size: Long) {
    val isPdf get() = mime == PDF

    companion object {
        const val PDF = "application/pdf"
    }
}

@Serializable
data class Item(
    val id: String,
    val type: ItemType,
    val title: String,
    /** Whose it is. */
    val person: String = "",
    val tags: List<String> = emptyList(),
    val favourite: Boolean = false,
    val fields: List<Field> = emptyList(),
    val notes: String = "",
    val scans: List<Scan> = emptyList(),
    /** How many days before a date to remind of it. With none, there is no reminder. */
    val remindDays: List<Int> = REMIND_DAYS,
    val created: Instant,
    val updated: Instant,
) {
    /** What is in a field of the template, or nothing. */
    operator fun get(key: String): String = fields.find { it.key == key }?.value.orEmpty()

    companion object {
        val REMIND_DAYS = listOf(30, 7, 1)
    }
}
