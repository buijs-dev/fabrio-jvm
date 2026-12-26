// The wire model of the `Reading` schema of api.json, as Fabrio represents each schema (docs/internals/mapping.md).
// Fabrio does not generate wire models yet: the compile test compiles the mappers against this one.
package com.example.api.model

import dev.buijs.fabrio.http.wire.Presence
import java.math.BigDecimal
import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.UUID

data class Reading(
    val flag: Boolean? = null,
    val i32Long: Long? = null,
    val i32Decimal: BigDecimal? = null,
    val i32Double: Double? = null,
    val i64Int: Int? = null,
    val i64Decimal: BigDecimal? = null,
    val i64Text: String? = null,
    val decimalInt: Int? = null,
    val decimalLong: Long? = null,
    val decimalText: String? = null,
    val f64Int: Int? = null,
    val f64Long: Long? = null,
    val f64Decimal: BigDecimal? = null,
    val textUuid: UUID? = null,
    val textDateTime: OffsetDateTime? = null,
    val textDate: LocalDate? = null,
    val textUri: URI? = null,
    val uuidText: String? = null,
    val dateText: String? = null,
    val time: LocalTime? = null,
    val textTime: LocalTime? = null,
    val local: String? = null,
    val localFormat: LocalDateTime? = null,
    val zoned: String? = null,
    val instantDateTime: OffsetDateTime? = null,
    val instantText: String? = null,
    val offsetText: String? = null,
    val duration: String? = null,
    val period: String? = null,
    val bytes: String? = null,
    val ids: List<String>? = null,
    val ref: String? = null,
    val blob: String? = null,
    val anything: Any? = null,
    val i32Plain: Long? = null,
    val maybe: Presence<String?>,
)
