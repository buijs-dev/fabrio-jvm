// A stub of the mapping runtime of Fabrio, for the compile test: only what generated code calls.
package dev.buijs.fabrio.mapping

import java.math.BigDecimal
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.Period
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Base64
import java.util.UUID

class MappingException(
    message: String,
) : RuntimeException(message)

fun <T> requireMapped(
    value: T?,
    located: String,
): T = value ?: throw MappingException(located)

fun <T> requireDistinct(
    values: List<T>,
    located: String,
): Set<T> = values.toSet().takeIf { it.size == values.size } ?: throw MappingException(located)

fun <K, V> requireDistinctKeys(
    entries: List<Pair<K, V>>,
    located: String,
): Map<K, V> = entries.toMap().takeIf { it.size == entries.size } ?: throw MappingException(located)

/** The conversions of the table of M3.13: `<from>To<To>`, with where it failed when the conversion is guarded. */
object Converters {
    inline fun <reified E : Enum<E>> enumByName(
        value: Any?,
        located: String,
    ): E {
        val name = (value as? Enum<*>)?.name ?: value.toString()
        return enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: throw MappingException(located)
    }

    private inline fun <T> guarded(
        located: String,
        convert: () -> T,
    ): T = runCatching(convert).getOrElse { throw MappingException(located) }

    // Widening: no value fails.
    fun intToLong(value: Int): Long = value.toLong()

    fun intToBigDecimal(value: Int): BigDecimal = BigDecimal.valueOf(value.toLong())

    fun intToDouble(value: Int): Double = value.toDouble()

    fun longToBigDecimal(value: Long): BigDecimal = BigDecimal.valueOf(value)

    fun instantToOffsetDateTime(value: Instant): OffsetDateTime = value.atOffset(ZoneOffset.UTC)

    fun offsetDateTimeToInstant(value: OffsetDateTime): Instant = value.toInstant()

    // Narrowing: a value out of range, or with a fraction, fails.
    fun longToInt(
        value: Long,
        located: String,
    ): Int = guarded(located) { Math.toIntExact(value) }

    fun bigDecimalToInt(
        value: BigDecimal,
        located: String,
    ): Int = guarded(located) { value.intValueExact() }

    fun bigDecimalToLong(
        value: BigDecimal,
        located: String,
    ): Long = guarded(located) { value.longValueExact() }

    fun doubleToInt(
        value: Double,
        located: String,
    ): Int = guarded(located) { BigDecimal(value).intValueExact() }

    fun doubleToLong(
        value: Double,
        located: String,
    ): Long = guarded(located) { BigDecimal(value).longValueExact() }

    fun longToDouble(
        value: Long,
        located: String,
    ): Double = value.toDouble().also { if (BigDecimal(it).compareTo(BigDecimal.valueOf(value)) != 0) throw MappingException(located) }

    fun bigDecimalToDouble(
        value: BigDecimal,
        located: String,
    ): Double = value.toDouble().also { if (BigDecimal(it.toString()).compareTo(value) != 0) throw MappingException(located) }

    fun doubleToBigDecimal(
        value: Double,
        located: String,
    ): BigDecimal = guarded(located) { BigDecimal(value.toString()) }

    // Text: written as the wire writes it, read back guarded.
    fun intToString(value: Int): String = value.toString()

    fun stringToInt(
        value: String,
        located: String,
    ): Int = guarded(located) { value.toInt() }

    fun longToString(value: Long): String = value.toString()

    fun stringToLong(
        value: String,
        located: String,
    ): Long = guarded(located) { value.toLong() }

    fun bigDecimalToString(value: BigDecimal): String = value.toPlainString()

    fun stringToBigDecimal(
        value: String,
        located: String,
    ): BigDecimal = guarded(located) { BigDecimal(value) }

    fun uuidToString(value: UUID): String = value.toString()

    fun stringToUuid(
        value: String,
        located: String,
    ): UUID =
        guarded(located) {
            // UUID.fromString drops the digits of a group that is too long.
            UUID.fromString(value).also { require(it.toString().equals(value, ignoreCase = true)) }
        }

    fun uriToString(value: URI): String = value.toString()

    fun stringToUri(
        value: String,
        located: String,
    ): URI =
        guarded(located) {
            // URI also takes a relative reference, which is no `uri` without a scheme.
            URI(value).also { require(it.isAbsolute) }
        }

    fun byteArrayToString(value: ByteArray): String = Base64.getEncoder().encodeToString(value)

    fun stringToByteArray(
        value: String,
        located: String,
    ): ByteArray = guarded(located) { Base64.getDecoder().decode(value) }

    fun instantToString(value: Instant): String = value.toString()

    fun stringToInstant(
        value: String,
        located: String,
    ): Instant = guarded(located) { OffsetDateTime.parse(value).toInstant() }

    fun offsetDateTimeToString(value: OffsetDateTime): String = value.toString()

    fun stringToOffsetDateTime(
        value: String,
        located: String,
    ): OffsetDateTime = guarded(located) { OffsetDateTime.parse(value) }

    fun localDateToString(value: LocalDate): String = value.toString()

    fun stringToLocalDate(
        value: String,
        located: String,
    ): LocalDate = guarded(located) { LocalDate.parse(value) }

    fun localTimeToString(value: LocalTime): String = value.toString()

    fun stringToLocalTime(
        value: String,
        located: String,
    ): LocalTime = guarded(located) { LocalTime.parse(value) }

    fun localDateTimeToString(value: LocalDateTime): String = value.toString()

    fun stringToLocalDateTime(
        value: String,
        located: String,
    ): LocalDateTime = guarded(located) { LocalDateTime.parse(value) }

    fun zonedDateTimeToString(value: ZonedDateTime): String = value.toString()

    fun stringToZonedDateTime(
        value: String,
        located: String,
    ): ZonedDateTime = guarded(located) { ZonedDateTime.parse(value) }

    fun durationToString(value: Duration): String = value.toString()

    fun stringToDuration(
        value: String,
        located: String,
    ): Duration = guarded(located) { Duration.parse(value) }

    fun periodToString(value: Period): String = value.toString()

    fun stringToPeriod(
        value: String,
        located: String,
    ): Period = guarded(located) { Period.parse(value) }
}
