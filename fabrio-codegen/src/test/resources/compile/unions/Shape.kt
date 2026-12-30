// The wire models of the union `Shape` of api.json and its variants, as Fabrio represents each schema
// (docs/internals/mapping.md). Fabrio does not generate wire models yet: the compile test compiles the mappers against
// these.
package com.example.api.model

sealed interface Shape

data class Dot(
    val kind: String? = null,
) : Shape

data class Box(
    val kind: String? = null,
    val size: Long? = null,
) : Shape

data class Holder(
    val shape: Shape? = null,
)
