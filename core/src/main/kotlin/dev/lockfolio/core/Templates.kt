package dev.lockfolio.core

import dev.lockfolio.core.FieldType.DATE
import dev.lockfolio.core.FieldType.MONTH
import dev.lockfolio.core.FieldType.NUMBER
import dev.lockfolio.core.FieldType.PERIOD
import dev.lockfolio.core.FieldType.PHONE
import dev.lockfolio.core.FieldType.TEXT

/** A field that a type of item starts with. [suggestions] are only offered: anything else can be typed as well. */
class Slot(
    val key: String,
    val label: String,
    val type: FieldType = TEXT,
    val secret: Boolean = false,
    val due: Boolean = false,
    val suggestions: List<String> = emptyList(),
) {
    val empty get() = Field(key, label, type, "", secret, due)
}

/** What a type of item is made of. [scans] are names for its first pictures, in the order in which people take them. */
class Template(val hint: String, val slots: List<Slot>, val scans: List<String> = emptyList())

/** The keys that something in the app depends on. */
object Keys {
    const val NUMBER = "number"
    const val NETWORK = "network"
    const val SECURITY_CODE = "code"
    const val BOUGHT = "bought"
    const val WARRANTY = "warranty"
}

val ItemType.template: Template
    get() = when (this) {
        ItemType.IDENTITY -> IDENTITY
        ItemType.CARD -> CARD
        ItemType.BANK -> BANK
        ItemType.INSURANCE -> INSURANCE
        ItemType.VEHICLE -> VEHICLE
        ItemType.WARRANTY -> WARRANTY
        ItemType.NOTE -> NOTE
        ItemType.CUSTOM -> CUSTOM
    }

private val IDENTITY = Template(
    "Passport, licence, national ID",
    listOf(
        Slot(
            "kind", "Document",
            suggestions = listOf("Passport", "Driving licence", "National ID", "Aadhaar", "PAN card", "Voter ID", "Residence permit", "Birth certificate"),
        ),
        Slot(Keys.NUMBER, "Number", secret = true),
        Slot("name", "Name as printed"),
        Slot("issued", "Issue date", DATE),
        Slot("expiry", "Expiry date", DATE, due = true),
        Slot("authority", "Issuing authority"),
    ),
    scans = listOf("Front", "Back"),
)

private val CARD = Template(
    "Credit, debit, travel card",
    listOf(
        Slot("bank", "Bank"),
        Slot(Keys.NUMBER, "Card number", NUMBER, secret = true),
        Slot(Keys.NETWORK, "Network", suggestions = CardNetwork.entries.map { it.title }),
        Slot("name", "Name on card"),
        Slot("expiry", "Valid until", MONTH, due = true),
        Slot(Keys.SECURITY_CODE, "Security code", NUMBER, secret = true),
        Slot("helpline", "Helpline", PHONE),
    ),
    scans = listOf("Front", "Back"),
)

private val BANK = Template(
    "Account and branch numbers",
    listOf(
        Slot("bank", "Bank"),
        Slot("holder", "Account holder"),
        Slot(Keys.NUMBER, "Account number", secret = true),
        Slot("branch", "Branch or routing code"),
        Slot("kind", "Account type", suggestions = listOf("Savings", "Current", "Salary", "Joint", "Fixed deposit")),
    ),
    scans = listOf("Cheque or passbook"),
)

private val INSURANCE = Template(
    "Health, life, vehicle, home",
    listOf(
        Slot("insurer", "Insurer"),
        Slot(Keys.NUMBER, "Policy number"),
        Slot("kind", "Kind", suggestions = listOf("Health", "Life", "Vehicle", "Home", "Travel")),
        Slot("people", "People covered"),
        Slot("premium", "Premium"),
        Slot("renewal", "Renewal date", DATE, due = true),
        Slot("helpline", "Claims helpline", PHONE),
    ),
    scans = listOf("Policy"),
)

private val VEHICLE = Template(
    "Registration, insurance, emission test",
    listOf(
        Slot(Keys.NUMBER, "Registration number"),
        Slot("certificate", "Registration certificate"),
        Slot("registered", "Registration valid until", DATE, due = true),
        Slot("insured", "Insurance valid until", DATE, due = true),
        Slot("emissions", "Emission test valid until", DATE, due = true),
    ),
    scans = listOf("Registration certificate", "Insurance", "Emission test"),
)

private val WARRANTY = Template(
    "What you bought, and until when it is covered",
    listOf(
        Slot("product", "Product"),
        Slot("serial", "Serial number"),
        Slot("seller", "Seller"),
        Slot("price", "Price"),
        Slot(Keys.BOUGHT, "Purchase date", DATE),
        Slot(Keys.WARRANTY, "Warranty", PERIOD, due = true),
    ),
    scans = listOf("Receipt", "Warranty card"),
)

private val NOTE = Template("Anything to write down", emptyList())

private val CUSTOM = Template("With fields of your own", emptyList())

/**
 * Every field to show when an item is filled in: those of its template in their order, whether or not there is something
 * in them, and then the owner's own. A field that is [hidden] still shows once there is something in it.
 */
fun Item.form(hidden: Set<String> = emptySet()): List<Field> {
    val slots = type.template.slots
    val ofTemplate = slots.mapNotNull { slot -> fields.find { it.key == slot.key && it.value.isNotBlank() } ?: slot.empty.takeIf { slot.key !in hidden } }
    return ofTemplate + fields.filter { field -> slots.none { it.key == field.key } }
}

/** What is worth keeping of a filled in form: no empty lines, and no spaces around the values. */
fun List<Field>.filledIn(): List<Field> = map { it.copy(label = it.label.trim(), value = it.value.trim()) }
    .filter { it.value.isNotEmpty() || (it.key == null && it.label.isNotEmpty()) }

/** A name for the next picture of an item: what a template expects there, or else a number. */
fun Item.nextScanName(): String {
    val taken = scans.map { it.name }.toSet()
    return type.template.scans.find { it !in taken }
        ?: generateSequence(scans.size + 1) { it + 1 }.map { "Page $it" }.first { it !in taken }
}
