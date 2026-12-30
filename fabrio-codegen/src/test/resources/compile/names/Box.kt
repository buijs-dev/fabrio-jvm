// The wire model of the `Box` schema of api.json, as Fabrio represents each schema (docs/internals/mapping.md).
// Fabrio does not generate wire models yet: the compile test compiles the mappers against this one.
package com.example.api.model

data class Box(
    val `object`: String? = null,
    val `in`: String? = null,
    val `is`: List<String>? = null,
    val grid: List<Long>? = null,
    val pin: Pin? = null,
    val pins: List<Pin>? = null,
    val maybe: List<Pin?>? = null,
    val counts: List<Long?>? = null,
    val slots: List<Long>? = null,
)
