// The wire models of the `Shelf` and `Size` schemas of api.json, as Fabrio represents each schema
// (docs/internals/mapping.md). Fabrio does not generate wire models yet: the compile test compiles the mappers against
// these.
package com.example.api.model

data class Shelf(
    val list: List<ListEnum>? = null,
    val set: List<SetEnum>? = null,
    val map: Map<String, MapEnum>? = null,
    val maybe: List<MaybeEnum?>? = null,
    val named: List<Size>? = null,
    val rest: List<RestEnum>? = null,
    val tags: List<String>? = null,
) {
    enum class ListEnum(val value: String) { S("s"), L("l") }

    enum class SetEnum(val value: String) { S("s"), L("l") }

    enum class MapEnum(val value: String) { S("s"), L("l") }

    enum class MaybeEnum(val value: String) { S("s"), L("l") }

    enum class RestEnum(val value: String) { S("s"), L("l"), X_L("x-l") }
}

enum class Size(val value: String) { S("s"), L("l") }
