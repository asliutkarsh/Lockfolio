package dev.paperkeep.core

/** Who runs a payment card. The first digits of its number tell. [length] is how many digits a number usually has. */
enum class CardNetwork(val title: String, val length: Int, private vararg val starts: IntRange) {
    VISA("Visa", 16, 4..4),
    MASTERCARD("Mastercard", 16, 51..55, 2221..2720),
    RUPAY("RuPay", 16, 508500..508999, 606985..607984, 608001..608500, 652150..653149, 8172..8199, 82..82),
    AMERICAN_EXPRESS("American Express", 15, 34..34, 37..37),
    DISCOVER("Discover", 16, 6011..6011, 644..649, 65..65),
    DINERS_CLUB("Diners Club", 14, 300..305, 3095..3095, 36..36, 38..39),
    JCB("JCB", 16, 3528..3589),
    UNIONPAY("UnionPay", 16, 62..62, 810..816, 8170..8171),
    MAESTRO("Maestro", 16, 5018..5018, 5020..5020, 5038..5038, 5893..5893, 6304..6304, 6759..6759, 6761..6763),
    MIR("Mir", 16, 2200..2204),
    ;

    companion object {
        /** Null while the digits could still turn out to be from another network. */
        fun of(number: String): CardNetwork? {
            val digits = number.filter(Char::isDigit)
            val ranges = entries.flatMap { network -> network.starts.map { network to it } }
            // Some ranges lie within others. RuPay has a few of the numbers that start with 65, and Discover the rest.
            val (network, range) = ranges.filter { (_, range) -> range.size <= digits.length && range.fits(digits) }.maxByOrNull { (_, range) -> range.size } ?: return null
            val mayBeAnother = ranges.any { (other, narrower) -> other != network && narrower.size > range.size && narrower.size > digits.length && narrower.fits(digits) }
            return network.takeUnless { mayBeAnother }
        }

        private val IntRange.size get() = first.toString().length

        /** Whether a number that starts with [digits] is in this range, or can still get there. */
        private fun IntRange.fits(digits: String): Boolean {
            val known = digits.take(size)
            return known.padEnd(size, '0').toInt() <= last && known.padEnd(size, '9').toInt() >= first
        }
    }
}

object CardNumber {
    /** Whether the checksum is right. Null while there are too few digits to say. */
    fun isRight(number: String): Boolean? {
        val digits = number.filter(Char::isDigit)
        return if (digits.length < (CardNetwork.of(digits)?.length ?: 16)) null else luhn(digits)
    }

    /** The checksum of card numbers. It finds any single wrong digit, and most that are swapped. */
    fun luhn(digits: String): Boolean = digits.isNotEmpty() && digits.reversed().withIndex().sumOf { (i, digit) ->
        val value = digit.digitToInt() * (1 + i % 2)
        value / 10 + value % 10
    } % 10 == 0

    /** After how many digits there is a gap on the card. */
    fun gaps(number: String): List<Int> = when (CardNetwork.of(number)) {
        CardNetwork.AMERICAN_EXPRESS, CardNetwork.DINERS_CLUB -> listOf(4, 10)
        else -> listOf(4, 8, 12, 16)
    }

    /** As it is printed on the card: `4111 1111 1111 1111`. */
    fun spaced(number: String): String {
        val gaps = gaps(number)
        return buildString { number.filter(Char::isDigit).forEachIndexed { i, digit -> if (i in gaps) append(' '); append(digit) } }
    }
}
