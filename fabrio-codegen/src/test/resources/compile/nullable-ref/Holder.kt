// The wire models of the `Holder` and `Tag` schemas of api.json, as Fabrio represents each schema
// (docs/internals/mapping.md): a required property that admits null is a `Presence`. Fabrio does not generate wire
// models yet: the compile test compiles the mappers against these.
package com.example.api.model

import dev.buijs.fabrio.http.wire.Presence

data class Holder(
    val tag: Presence<Tag?>,
    val tags: List<Tag?>? = null,
)

data class Tag(
    val name: String? = null,
)
