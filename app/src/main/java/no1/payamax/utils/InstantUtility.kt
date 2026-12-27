package no1.payamax.utils

object InstantUtility {
    fun fromCompact(textual: String): Jinstant {
        val parts = textual.split(".")
        if (parts.size != 2) {
            throw IllegalArgumentException("")
        }
        val millis = parts[0].toLongOrNull()
        val nanos = parts[1].toLongOrNull()
        if (millis == null || nanos == null) {
            throw IllegalArgumentException("")
        }
        if (1_000_000_000 < nanos) {
            throw IllegalArgumentException("")
        }
        return Jinstant.ofEpochSecond(millis, nanos)
    }
    fun toCompact(instant: Jinstant): String {
        return "${instant.epochSecond}.${instant.nano.toString().padStart(9, '0')}"
    }
}


fun Jinstant.toCompact(): String {
    return "${epochSecond}.${nano.toString().padStart(9, '0')}"
}