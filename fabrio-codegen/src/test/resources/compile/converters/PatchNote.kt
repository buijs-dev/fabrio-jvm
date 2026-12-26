// The wire model of the `PatchNote` schema of api.json, as Fabrio represents each schema (docs/internals/mapping.md).
// Fabrio does not generate wire models yet: the compile test compiles the mappers against this one.
package com.example.api.model

data class PatchNote(
    val at: String? = null,
    val seen: String? = null,
)
