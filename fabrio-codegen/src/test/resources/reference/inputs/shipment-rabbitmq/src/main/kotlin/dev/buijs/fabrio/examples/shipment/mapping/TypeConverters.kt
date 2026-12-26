package dev.buijs.fabrio.examples.shipment.mapping

import dev.buijs.fabrio.entity.core.spi.TypeConverter
import jakarta.enterprise.context.ApplicationScoped
import java.time.LocalDate

/** Rialto persistence scalar mapping: PostgreSQL DATE values retain their calendar date. */
@ApplicationScoped
class ShipmentDateConverter : TypeConverter<Any, LocalDate> {
    override fun convert(raw: Any?): LocalDate? = when (raw) {
        null -> null
        is LocalDate -> raw
        else -> throw IllegalArgumentException(
            "Expected a PostgreSQL DATE, got ${raw.javaClass.name}",
        )
    }
}
