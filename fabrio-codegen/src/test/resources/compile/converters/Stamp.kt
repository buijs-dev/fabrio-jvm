// The wire model of the `Stamp` schema of api.json, as Fabrio represents each schema (docs/internals/mapping.md).
// Fabrio does not generate wire models yet: the compile test compiles the mappers against this one.
package com.example.api.model

import dev.buijs.fabrio.http.wire.Presence

data class Stamp(
    val skipped: Presence<String?>,
    val required: String? = null,
    val passed: Presence<String?>,
    val all: List<String>? = null,
    val unique: List<String>? = null,
    val each: List<String>? = null,
)
