/**
 * Copyright (c) 2021 - 2026 Buijs Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 */
package dev.buijs.fabrio.codegen.mapping

import dev.buijs.fabrio.codegen.emit.CONVERTERS
import dev.buijs.fabrio.codegen.emit.FileNames
import dev.buijs.fabrio.codegen.emit.MAPPING_EXCEPTION
import dev.buijs.fabrio.codegen.emit.PATCH_FIELD
import dev.buijs.fabrio.codegen.emit.REQUIRE_DISTINCT
import dev.buijs.fabrio.codegen.emit.REQUIRE_DISTINCT_KEYS
import dev.buijs.fabrio.codegen.emit.REQUIRE_MAPPED
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.types.DomainEnum
import dev.buijs.fabrio.codegen.types.ExternalConverter
import dev.buijs.fabrio.codegen.types.FieldSpec
import dev.buijs.fabrio.codegen.types.KotlinType
import dev.buijs.fabrio.codegen.types.MemberPair
import dev.buijs.rialto.core.model.api.MappingDuplicatePolicy

/**
 * Writes the expressions that turn one [mapped] value of one side into the other.
 *
 * A nested model goes through its own mapper, which [index] finds. A collection is converted element by element, and a
 * value class through its property. Other types go through the runtime converters.
 *
 * [names] decides how an expression names a class or function. [mapping] is the expression that holds the custom
 * mappings. That is `mapping` in a mapper, and `this` in the class that implements them.
 */
internal class Conversion(
    private val mapped: MappedValue,
    private val index: MappingIndex,
    private val names: FileNames,
    private val mapping: String,
) {
    private val spec: FieldSpec = mapped.spec

    private val toDto: Boolean = mapped.toDto

    private val converter: ExternalConverter? = mapped.converter

    private val domain: KotlinType = spec.type

    /** The value class that the domain holds, or the value class of the identity that it holds. */
    private val wrapperClass: String = (spec.identity?.type ?: domain.innermost).source

    /** The entity that the domain holds while the wire has its identity, or `null` when it holds none. */
    private val entityClass: String? = spec.identity?.let { domain.innermost.source }

    /** Returns the expression for the wire value of the domain value [read]. */
    fun toWire(read: String): String {
        val value =
            convert(
                read,
                sourceNullable = spec.nullable,
                targetNullable = mapped.property.kotlinNullable,
            )
        return mapped.property.presence?.let { "${names.expression(it)}.of($value)" } ?: value
    }

    /** Returns the expression for the domain value of [read], a property of the wire model. */
    fun toDomain(read: String): String {
        val presence = mapped.property.presence != null
        return when {
            spec.patch -> patch(read)
            presence -> convert("$read.orElse(null)", sourceNullable = true, spec.nullable)
            else -> convert(read, sourceNullable = true, spec.nullable)
        }
    }

    /**
     * Returns the `PatchField` of the wire value [read].
     *
     * A null that is present clears a nullable field, and fails toward a required field (M3.2, M3.4).
     */
    private fun patch(read: String): String {
        val field = names.expression(PATCH_FIELD)
        if (mapped.property.presence != null) {
            val value = convert("$read.get()", sourceNullable = true, spec.nullable)
            return "if ($read.isPresent) $field.Value($value) else $field.Unset"
        }

        // Present is not null here; a value the conversion gives toward a required field must be there (M3.2).
        val value = convert("it", sourceNullable = false, spec.nullable)
        return "$read?.let { $field.Value($value) } ?: $field.Unset"
    }

    /**
     * Returns the expression that converts [value].
     *
     * The value may be null when [sourceNullable] is set, and the target may be null when [targetNullable] is set. A
     * null toward a required target fails. It never becomes empty or a default (M3.2, M3.4).
     */
    fun convert(
        value: String,
        sourceNullable: Boolean,
        targetNullable: Boolean,
    ): String {
        val from = if (toDto) domain else mapped.property.type
        val to = if (toDto) mapped.property.type else domain
        val whole = mapped.wholeConverter
        if (whole != null) {
            return whole(whole, value, sourceNullable, targetNullable)
        }

        val element = convert(Operand("it"), from, to).text
        return when {
            sourceNullable && !targetNullable -> convert(Operand(required(Operand(value))), from, to).text
            sourceNullable && element != "it" -> "$value?.let { $element }"
            else -> convert(Operand(value), from, to).text
        }
    }

    /**
     * Returns the call of a [converter] for the whole value.
     *
     * The converter only gets a null with `nulls: pass`. A required target needs a value from the converter.
     */
    private fun whole(
        converter: ExternalConverter,
        value: String,
        sourceNullable: Boolean,
        targetNullable: Boolean,
    ): String {
        val skipsNull = sourceNullable && !converter.nullsPass
        val call = "${names.expression(converter.name)}.convert(${if (skipsNull) "it" else value})"
        val converted = if (skipsNull) "$value?.let { $call }" else call
        return if (targetNullable) converted else required(Operand(converted))
    }

    /**
     * Converts [x] from the type [from] to the type [to].
     *
     * What the contract says about the value comes before what the two types need. The converter of an element comes
     * first (M3.8, M3.9), and then the form of the value itself ([ownForm]). This order also holds when a side takes
     * any value, such as `json` or a schema without a type.
     */
    private fun convert(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code =
        if (converter != null && x.place.subscripts.isNotEmpty()) {
            element(converter, x)
        } else {
            ownForm(x, from, to) ?: byType(x, from, to)
        }

    /**
     * Converts a value class, an enum or the identity of an entity by the form that the contract gives it.
     *
     * The result is `null` for any other value.
     */
    private fun ownForm(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code? {
        // An entity as its identity: only toward the wire, as an identity gives no entity (the pass rejects it).
        val isIdentity = from.source == entityClass && to !is KotlinType.Model
        return when {
            spec.wraps != null && wrapperClass in setOf(from.source, to.source) -> {
                wrapped(x, from, to, spec.wraps)
            }
            isIdentity -> {
                val identity = "${x.text}.${identifier(spec.identity!!.property)}"
                convert(x.copy(text = identity), spec.identity.type, to)
            }
            isEnum(from, to) -> {
                enum(x, from, to)
            }
            else -> {
                null
            }
        }
    }

    /** Returns whether [from] and [to] are an enum and its other side, rather than collections of them. */
    private fun isEnum(
        from: KotlinType,
        to: KotlinType,
    ): Boolean {
        val wire = if (toDto) to else from
        val single = from.element == null && to.element == null
        val related = spec.enum != null || wire is KotlinType.InlineEnum
        return single && related
    }

    /** Converts a value without a form of its own in the contract, by what the two sides hold. */
    private fun byType(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code {
        val wire = if (toDto) to else from
        return when {
            // Any value goes in, a collection by its elements, and comes out as what the other side holds.
            to == KotlinType.ANY -> if (from.element == null) Code(x.text) else elements(x, from)
            from == KotlinType.ANY -> untyped(x, to)
            wire is KotlinType.ListOf -> collection(x, from, to)
            // A map of the contract is a map on the wire (M3.13).
            wire is KotlinType.MapOf -> map(x, from as KotlinType.MapOf, to as KotlinType.MapOf)
            wire is KotlinType.Model -> Code(nested(x))
            else -> scalar(x, from, to)
        }
    }

    /**
     * Converts the elements of the collection [x] toward a side that takes any value.
     *
     * The result is a list, or a map with its keys as text. An element may be null there.
     */
    private fun elements(
        x: Operand,
        from: KotlinType,
    ): Code =
        if (from is KotlinType.MapOf) {
            map(x, from, KotlinType.MapOf(TEXT, KotlinType.ANY, nullableValues = true))
        } else {
            collection(x, from, KotlinType.ListOf(KotlinType.ANY, nullableItems = true))
        }

    /**
     * Converts an element with its [converter].
     *
     * A null from the converter fails, unless the element may be null (M4.4).
     */
    private fun element(
        converter: ExternalConverter,
        x: Operand,
    ): Code {
        val call = "${names.expression(converter.name)}.convert(${x.text})"
        return if (x.place.nullable) Code(call) else Code(required(x.copy(text = call)), fails = true)
    }

    /**
     * Converts a value class that holds a [wrapped] type.
     *
     * Toward the wire, the property of the class is converted. Toward the domain, the converted value goes into the
     * class.
     */
    private fun wrapped(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
        wrapped: KotlinType,
    ): Code =
        if (from.source == wrapperClass) {
            convert(x.copy(text = "${x.text}.value"), wrapped, to)
        } else {
            convert(x, from, wrapped).map { "${names.expression(wrapperClass)}($it)" }
        }

    /**
     * Converts the nested model [x] through its own mapper.
     *
     * [MapperPass] rejects a nested model without a mapper (`RIALTO-G010`).
     */
    private fun nested(x: Operand): String {
        val mapper = index.mapper(mapped.nested!!)
        val argument = if (index.needsMapping(mapper)) mapping else ""
        return "${x.text}.${mapper.function(toDto)}($argument)"
    }

    private fun scalar(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code {
        if (from.source == to.source) {
            return Code(x.text)
        }

        val (converter, guarded) = ScalarConversions.of(from.source, to.source)
        val function = names.expression(converter)
        return if (guarded) {
            Code("$function(${x.text}, ${located(x.place)})", fails = true)
        } else {
            Code("$function(${x.text})")
        }
    }

    /**
     * Converts [x], a value of `json` or of a schema without a type, to the type [to].
     *
     * A collection is checked element by element and key by key, because its class does not say what it holds.
     */
    private fun untyped(
        x: Operand,
        to: KotlinType,
    ): Code =
        when (to) {
            is KotlinType.MapOf -> {
                val map = required(x.copy(text = "${x.text} as? kotlin.collections.Map<*, *>"))
                val from = KotlinType.MapOf(TEXT, KotlinType.ANY, nullableValues = true)
                map(x.copy(text = map), from, to, untyped = true).copy(fails = true)
            }
            is KotlinType.ListOf, is KotlinType.SetOf -> {
                val list = required(x.copy(text = "${x.text} as? kotlin.collections.List<*>"))
                val from = KotlinType.ListOf(KotlinType.ANY, nullableItems = true)
                collection(x.copy(text = list), from, to).copy(fails = true)
            }
            else -> {
                Code(required(x.copy(text = "${x.text} as? ${to.source}")), fails = true)
            }
        }

    /**
     * Converts the list or set [x] element by element.
     *
     * A failing element is reported with its index (M4.4). Rialto has no collection of collections (K006). An element
     * is therefore only a collection itself on the wire, against `json`.
     */
    private fun collection(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code {
        val place = x.place.element(MapperLocals.INDEX, nullable = to.elementNullable)
        val element = convert(Operand("it", place), from.element!!, to.element!!)
        val each = nullableElement(element, from.elementNullable, place)
        val mapped =
            when {
                each.text == "it" -> x.text
                each.fails -> "${x.text}.mapIndexed { ${place.subscripts.last()}, it -> ${each.text} }"
                else -> "${x.text}.map { ${each.text} }"
            }

        // Toward a set the source is the wire list; toward the wire a domain set becomes a list.
        val isList = mapped != x.text || from is KotlinType.ListOf
        // A list the schema declares unique, with its elements as they are: validation rejected duplicates (M4.5).
        val unique = (from as? KotlinType.ListOf)?.unique == true
        val distinct = mapped == x.text && unique
        val collected =
            when {
                to !is KotlinType.SetOf -> if (isList) mapped else "$mapped.toList()"
                distinct -> "$mapped.toSet()"
                else -> toSet(mapped)
            }

        return Code(collected, each.fails)
    }

    /**
     * Converts the list [x] to a set by the declared duplicate policy (M4.5).
     *
     * The policy rejects duplicates by default, so they never disappear silently.
     */
    private fun toSet(x: String): String =
        if (spec.onDuplicate == MappingDuplicatePolicy.KEEP_FIRST) {
            "$x.toSet()"
        } else {
            "${names.expression(REQUIRE_DISTINCT)}($x, ${located(Place.VALUE)})"
        }

    /**
     * Returns the conversion [element] of an element `it` that may be null when [fromNullable] is set.
     *
     * A null stays null toward an element that may be null. Toward an element that may not, the null fails with its
     * [place] (M3.2, M4.4). An external converter with `nulls: pass` takes the null itself (M3.9).
     */
    private fun nullableElement(
        element: Code,
        fromNullable: Boolean,
        place: Place,
    ): Code {
        if (!fromNullable || converter?.nullsPass == true) {
            return element
        }

        val converted = element.text != "it"
        return when {
            place.nullable -> if (converted) element.map { "it?.let { $it }" } else element
            converted -> Code("${required(Operand("it", place))}.let { ${element.text} }", fails = true)
            else -> Code(required(Operand("it", place)), fails = true)
        }
    }

    /**
     * Converts a map value by value and key by key, where a failure names the key (M4.4).
     *
     * **Keys.** A key is text on the wire (K2.12). Toward the domain, a key that does not have the right form fails.
     *
     * **Duplicates.** Two wire keys can give one domain key, such as `1` and `01`. They follow the duplicate policy,
     * which rejects by default (M4.5). Toward the wire, distinct keys stay distinct.
     */
    private fun map(
        x: Operand,
        from: KotlinType.MapOf,
        to: KotlinType.MapOf,
        untyped: Boolean = false,
    ): Code {
        val place = x.place.element(MapperLocals.KEY, nullable = to.nullableValues)
        val name = place.subscripts.last()
        val value = convert(Operand("it", place), from.value, to.value)
        val each = nullableElement(value, from.nullableValues, place)
        // The key of an untyped map is checked to be text, as the key of a map on the wire is.
        val source = if (untyped) required(Operand("$name as? ${TEXT.source}", place)) else name
        val key = key(Operand(source, place), from.key, to.key)
        val entries = "${x.text}.entries"
        val mapped =
            when {
                key != name && toDto -> "$entries.associate { ($name, it) -> $key to ${each.text} }"
                key != name -> distinctKeys("$entries.map { ($name, it) -> $key to ${each.text} }")
                each.text == "it" -> x.text
                else -> "${x.text}.mapValues { ($name, it) -> ${each.text} }"
            }

        return Code(mapped, each.fails)
    }

    /** Converts the key [x] of a map, an enum by its members and a scalar through its text. */
    private fun key(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): String {
        val enum = spec.keyEnum ?: return scalar(x, from, to).text
        // A key is a member of the contract, also in its string form on the wire: a key outside them fails.
        return EnumMembers(enum, enum.ownMembers, keep = false, fallback = null).convert(x, from, to).text
    }

    /** Returns the map of [pairs] toward the domain, by the duplicate policy of its keys (M4.5). */
    private fun distinctKeys(pairs: String): String =
        if (spec.onDuplicate == MappingDuplicatePolicy.KEEP_FIRST) {
            "$pairs.distinctBy { it.first }.toMap()"
        } else {
            "${names.expression(REQUIRE_DISTINCT_KEYS)}($pairs, ${located(Place.VALUE)})"
        }

    /**
     * Converts an enum value of the domain, of the wire model or of both.
     *
     * When only one side is an enum, the other side is text. The `members` of the mapping relate the values, as Rialto
     * requires (M3.5, `RIALTO-P050`). The runtime relates them by name when every name is equal.
     *
     * Against a side that takes any value, the mapping may declare no members. The enum is then its own text (M3.13).
     */
    private fun enum(
        x: Operand,
        from: KotlinType,
        to: KotlinType,
    ): Code {
        val wire = if (toDto) to else from
        if (KotlinType.ANY in setOf(from, to) && !spec.relatesMembers) {
            return ownText(wire).convert(x, from, to)
        }

        val fallback = if (toDto) spec.dtoFallback else spec.fallback
        val plain = fallback == null && wire is KotlinType.InlineEnum
        val byName = plain && spec.enum?.mapsByName(spec.members) == true
        return if (byName) {
            val function = "${names.expression(CONVERTERS)}.enumByName<${to.source}>"
            Code("$function(${x.text}, ${located(x.place)})", fails = true)
        } else {
            // Toward the wire `unknown: keep` keeps a member that the mapping does not name too, as its own text.
            val kept = spec.keptMembers.filter { toDto }
            EnumMembers(spec.enum, spec.members + kept, spec.keepUnknown, fallback).convert(x, from, to)
        }
    }

    /** Returns the members of the enum of the domain, or else of the [wire], each as its own text. */
    private fun ownText(wire: KotlinType): EnumMembers {
        val values = (wire as? KotlinType.InlineEnum)?.values.orEmpty().map { MemberPair(it, it) }
        return EnumMembers(spec.enum, spec.enum?.ownMembers ?: values, keep = true, fallback = null)
    }

    /**
     * Returns the wire text [x] as a value of the wire type [wire].
     *
     * A schema with a `format` such as `date` has a class of its own on the wire, so its text is converted (M3.1).
     */
    private fun wireValue(
        x: Operand,
        wire: KotlinType,
    ): String = if (WireFormat.of(wire) == null) x.text else scalar(x, TEXT, wire).text

    /**
     * Writes a `when` over [members] that compares with the value of the side that is read.
     *
     * [enum] is `null` for a domain value that is text.
     *
     * A value outside the members becomes [fallback]. Without a fallback, the enum keeps the value when [keep] is set
     * and the enum can hold unknown values. Otherwise the value fails.
     */
    private inner class EnumMembers(
        private val enum: DomainEnum?,
        private val members: List<MemberPair>,
        keep: Boolean,
        private val fallback: String?,
    ) {
        /** The nested class of the enum that holds an unknown value, or `null` when the mapping does not keep one. */
        private val holder: String? = enum?.holder?.takeIf { keep }

        /** The function of the enum that makes an unknown value from the wire value. */
        private val unknown: String? = enum?.unknown?.takeIf { keep }

        /**
         * Whether the `when` matches by class, as it does for a sealed domain enum toward the wire.
         *
         * An `enum class` is matched by name.
         */
        private val byClass: Boolean = toDto && enum?.sealed == true

        fun convert(
            x: Operand,
            from: KotlinType,
            to: KotlinType,
        ): Code {
            val byName = if (toDto) enum?.sealed == false else from is KotlinType.InlineEnum
            val subject =
                when {
                    byName -> "${x.text}.name"
                    // Another value than text is malformed, and no member that a fallback stands in for (M3.4).
                    from == KotlinType.ANY -> required(x.copy(text = "${x.text} as? ${TEXT.source}"))
                    else -> x.text
                }

            val cases =
                members.map { pair -> "${case(x, pair, from)} -> ${result(x, pair, to)}" }

            // The holder takes, or gives, the value as matched, which is read once.
            val matched = if (holder == null) subject else "val $KEPT = $subject"
            val other = wireValue(x.copy(text = "$KEPT.wire"), to)
            val kept = holder?.takeIf { toDto }?.let { "is ${from.source}.$it -> $other" }
            val otherwise =
                when {
                    fallback != null -> result(x, MemberPair(fallback, fallback), to)
                    unknown != null && !toDto -> unknown(unknown, x, from, to)
                    else -> "throw ${names.expression(MAPPING_EXCEPTION)}(${located(x.place, ": unknown enum member")})"
                }

            val all = cases + listOfNotNull(kept) + "else -> $otherwise"
            val guarded = from == KotlinType.ANY || listOf(from, to).any { WireFormat.of(it) != null }
            val fails = guarded || otherwise.startsWith("throw ")
            return Code("when ($matched) { ${all.joinToString("; ")} }", fails)
        }

        /**
         * Returns the condition that a value of [from] is the one of [pair].
         *
         * A value of the wire with a `format` is compared as a value of its class, because two texts can stand for one
         * value. For example, `2026-01-01T00:00Z` and `2026-01-01T00:00:00Z` are the same `date-time`.
         */
        private fun case(
            x: Operand,
            pair: MemberPair,
            from: KotlinType,
        ): String =
            when {
                byClass -> "is ${from.source}.${pair.member.removeSuffix("()")}"
                toDto -> kotlinString(pair.member)
                from is KotlinType.InlineEnum -> kotlinString(WireNaming.enumConstant(pair.wire))
                else -> wireValue(x.copy(text = kotlinString(pair.wire)), from)
            }

        private fun result(
            x: Operand,
            pair: MemberPair,
            to: KotlinType,
        ): String =
            when {
                to is KotlinType.InlineEnum -> constant(pair, to)
                toDto -> wireValue(x.copy(text = kotlinString(pair.wire)), to)
                enum == null -> kotlinString(pair.member)
                else -> "${names.expression(to.source)}.${pair.member}"
            }

        /** Returns the constant of the wire model for the value of [pair]. */
        private fun constant(
            pair: MemberPair,
            to: KotlinType,
        ): String = "${names.expression(to.source)}.${identifier(WireNaming.enumConstant(pair.wire))}"

        /**
         * Returns a new unknown value of the domain, which [function] makes from the text on the wire (M3.5).
         *
         * The text can be the name of a member in the contract. It is still unknown, because the mapping does not list
         * it. The wire value [x] always has a text, because Rialto rejects an enum on a number (M3.13).
         */
        private fun unknown(
            function: String,
            x: Operand,
            from: KotlinType,
            to: KotlinType,
        ): String {
            val kept = x.copy(text = KEPT)
            val text = if (WireFormat.of(from) == null) kept.text else scalar(kept, from, TEXT).text
            return "${names.expression(to.source)}.$function($text)"
        }
    }

    /** Returns the call that fails at run time with the place of [x] when [x] is null. */
    private fun required(x: Operand): String = "${names.expression(REQUIRE_MAPPED)}(${x.text}, ${located(x.place)})"

    /**
     * Returns the place of a value as a Kotlin string literal, with [reason] after it.
     *
     * The text names the property, and the mapping with its direction (M5.2). An element also has its index or key,
     * such as `at[3]`, or `at[3][0]` inside another collection (M4.4).
     */
    private fun located(
        place: Place,
        reason: String = "",
    ): String {
        val at = place.subscripts.joinToString("") { "[$$it]" }
        val field = kotlinString("${mapped.schema}.${mapped.property.specName}").dropLast(1)
        return field + at + kotlinString(" (${mapped.mapping})$reason").drop(1)
    }

    private companion object {
        /** The name that a `when` gives an enum value, so that the holder of an unknown value can use it. */
        const val KEPT = "value"

        val TEXT = KotlinType.Simple("kotlin.String")
    }
}

/** The expression [text] of a value to convert, with its [place]. */
private data class Operand(
    val text: String,
    val place: Place = Place.VALUE,
)

/** An expression, with whether it can fail and then names the place of the value. */
private data class Code(
    val text: String,
    val fails: Boolean = false,
) {
    fun map(transform: (String) -> String): Code = copy(text = transform(text))
}

/**
 * The place of a value that is being converted, either a value of its own or an element.
 *
 * [subscripts] are the locals with the index or key of the element and of the collections around it, the outermost
 * first. [nullable] is whether the target allows a null element, so that a converter may return one.
 */
private data class Place(
    val subscripts: List<String>,
    val nullable: Boolean,
) {
    /** Returns the place of an element of this collection, whose index or key is the local [name]. */
    fun element(
        name: String,
        nullable: Boolean,
    ): Place = Place(subscripts + MapperLocals.element(name, depth = subscripts.size + 1), nullable)

    companion object {
        val VALUE = Place(subscripts = emptyList(), nullable = false)
    }
}

/**
 * Returns whether the runtime can relate each of [members] by name.
 *
 * The names must be equal, also to those in the wire model. No two constants may differ in case alone, because the
 * runtime ignores case.
 */
private fun DomainEnum.mapsByName(members: List<MemberPair>): Boolean {
    val ambiguous = constants.values.groupBy { it.lowercase() }.any { it.value.size > 1 }
    if (sealed || ambiguous) {
        return false
    }

    return members.all { (value, constant) ->
        value == constant && WireNaming.enumConstant(value).equals(constant, ignoreCase = true)
    }
}
