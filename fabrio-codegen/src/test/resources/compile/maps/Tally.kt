// The wire models of the `Tally` and `Line` schemas of api.json, as Fabrio represents each schema
// (docs/internals/mapping.md). Fabrio does not generate wire models yet: the compile test compiles the mappers against
// these.
package com.example.api.model

data class Tally(
    val byColour: Map<String, Long>? = null,
    val byId: Map<String, String>? = null,
    val byDay: Map<String, String?>? = null,
    val byCount: Map<String, String>? = null,
    val byName: Map<String, String>? = null,
    val lines: Map<String, Line>? = null,
    val maybe: Map<String, Line?>? = null,
)

data class Line(
    val qty: Int? = null,
)
