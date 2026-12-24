// Authored converters of converters.rialto.yaml, each of the shape its null and scope policy calls (M3.9).
package q

import java.time.Instant

/** `nulls: skip`: never called with null, so its parameter is not nullable. Also per element of a list. */
object Parse {
    fun convert(value: String): Instant = Instant.parse(value)
}

object Format {
    fun convert(value: Instant): String = value.toString()
}

/** `nulls: pass`: called with null too, and decides what null becomes. */
object ParseOrNull {
    fun convert(value: String?): Instant? = value?.let(Instant::parse)
}

object FormatOrNull {
    fun convert(value: Instant?): String? = value?.toString()
}

/** `scope: whole` on a list: called once with the whole list, so it may also leave elements out. */
object ParseAll {
    fun convert(value: List<String>): List<Instant> = value.filter(String::isNotEmpty).map(Instant::parse)
}

object FormatAll {
    fun convert(value: List<Instant>): List<String> = value.map(Instant::toString)
}

/** `scope: whole` on a set: from the wire list to the domain set, and back. */
object ParseSet {
    fun convert(value: List<String>): Set<Instant> = value.map(Instant::parse).toSet()
}

object FormatSet {
    fun convert(value: Set<Instant>): List<String> = value.map(Instant::toString)
}

/** `nulls: skip` with a result that can be null: toward a required field the mapper fails on null (M3.2). */
object ParseLenient {
    fun convert(value: String): Instant? = runCatching { Instant.parse(value) }.getOrNull()
}
