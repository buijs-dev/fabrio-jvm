# Domain classes

In a contract-first build, Fabrio writes your domain classes from the `types` of the contract. This page explains which
class each type becomes and what that class checks. It is for a developer who works on the package
`dev.buijs.fabrio.codegen.domain`.

A build is contract-first when it sets `domainPackage` and no `typeIndex`. In a code-first build you write these classes
yourself, and most of this page does not apply. See
[Where do the domain classes come from?](../architecture.md#where-do-the-domain-classes-come-from) for the difference.

The section [Names](#how-does-a-name-become-a-kotlin-name) also holds for the mappers.

## Which class does a type become?

Each type becomes one Kotlin declaration in a file of its own:

| Contract | Kotlin |
|---|---|
| Entity, projection, value object with properties | A `data class` |
| One of these without properties, or with only a discriminator | A `data object` |
| Value object with `wraps` | A `@JvmInline value class` with the property `value` |
| Closed enum | An `enum class` |
| Extensible enum | A `sealed interface` with a `data object` for each member |
| Union | A `sealed interface` that its variants implement |

For example, this value object:

```yaml
Amount:
  kind: value
  properties:
    value: {type: "decimal(10,2)"}
    currency: {type: string, pattern: "^[A-Z]{3}$"}
```

becomes this class:

```kotlin
data class Amount(
    val value: java.math.BigDecimal,
    val currency: kotlin.String,
) {
    init {
        dev.buijs.fabrio.validation.api.Constraints()
            .check("value", this.value, VALUE_PRECISION)
            .check("currency", this.currency, CURRENCY_PATTERN)
            .throwIfFailed()
    }

    private companion object {
        val VALUE_PRECISION = dev.buijs.fabrio.validation.api.Constraint.Precision(10, 2)
        val CURRENCY_PATTERN = dev.buijs.fabrio.validation.api.Constraint.Pattern(kotlin.text.Regex("^[A-Z]{3}\\z"))
    }
}
```

The generated code writes the name of every type in full (D1.3). A name in your contract can therefore never clash with
an import.

**A scalar** becomes the class that `KotlinTypes.scalar` gives. For example, a `uuid` is a `java.util.UUID` and a
`decimal` is a `java.math.BigDecimal`.

**A reference to an entity** (`relation: reference`) becomes the type of its identity. This also holds for a reference
to a union of entities (D3.9). For example, a parcel does not hold the whole `Customer` but only its `CustomerId`.

**Shapes** and their commands are not generated yet.

**In the code:** `DomainPass` decides what each type becomes, and `DomainEmitter` writes it.

## How do I read an enum value?

Every generated enum has the property `wire` with the value in the contract, and the function `of(wire)` to find a
member. The two kinds of enum treat an unknown value in a different way:

| | Closed enum | Extensible enum |
|---|---|---|
| `Status.of("in-transit")` | `Status.InTransit` | `Status.InTransit` |
| `Status.of("lost")` | `null` | `Status.Other("lost")` |
| `Status.other("lost")` | Does not exist | `Status.Other("lost")` |

`other(wire)` always gives an `Other`, also for the name of a member. The mappers need that for a value that the mapping
does not list. The constructor of `Other` is `internal`, so only `of` and `other` make one.

## What does a union look like?

A union is a sealed interface that each variant implements. If its variants are entities, the interface has the identity
that they share:

```kotlin
sealed interface Shape

data class Box(
    val size: kotlin.Int,
) : q.Shape
```

**The discriminator is not in the classes,** also when a variant declares it as a property in the contract. The class
already tells which variant it is, so your code uses `when (shape) { is Box -> … }`. Only the mappers write the
discriminator ([Which discriminator does a variant write?](mapping.md#which-discriminator-does-a-variant-write)).

## When are the constraints checked?

A value object, entity or projection checks its constraints when you create it. An invalid object is therefore never
made. If a constraint fails, the constructor throws a `ValidationException`.

The exception has a `FieldError` for every failure, and not only for the first one. The code of a `FieldError` is the
keyword of the constraint, such as `maxLength` or `pattern`. For a `decimal(p,s)` it is `precision`.

**A class makes each constraint once.** The constraints are constants in the companion object, with a name such as
`CURRENCY_PATTERN`. Creating an object therefore does not compile a pattern or read a bound again. If another constant
already has that name, a number comes after it, such as `CURRENCY_PATTERN_2`.

**Only what applies is checked.** As in JSON Schema, a constraint only holds for the types that it is meant for.

**A property that wraps a scalar** is checked through its `value`.

**A projection** checks the constraints of the properties that its paths end in, because a mapper can also make a
projection from the wire.

**Do not change a collection afterwards.** The check only happens in the constructor, and the class keeps the `List`,
`Set`, `Map` or `ByteArray` that you give it. If you change that object later, nobody checks it again.

**In the code:** the runtime class `dev.buijs.fabrio.validation.api.Constraints` in `fabrio-foundation` does the checks.

## How does an invariant work?

An invariant is a rule that the contract cannot express, so you write it yourself. An entity and a value object can have
one. With `invariant: validCurrency` on `Amount`, the constructor calls `AmountInvariants.validCurrency(this)` after the
constraints.

You write that function in `domainPackage`. It throws a `ValidationException` with the code `invariant` for a value that
it rejects (D4.3). If the function does not exist, the code does not compile. See
[Getting started](https://fabrio.buijs.dev/getting-started/) for an example.

## When are two elements of a list equal?

A list with `uniqueItems` may not have two equal elements. Fabrio compares them as JSON does, which is not always how
Kotlin does it (D3.8).

| Element | How it compares |
|---|---|
| An entity | By its identity |
| A number | By its value, so `1` and `1.0` are equal. This also holds for a `BigInteger` |
| NaN or an infinity | Only equal to itself |
| Bytes | By their content |
| A list, set or map | Element by element |

**Value objects sometimes need a key.** The `equals` of a data class uses the `equals` of its fields. A `BigDecimal`
sees `1` and `1.0` as different, a `Double` does the same with `0.0` and `-0.0`, and a `ByteArray` only equals itself.

Fabrio therefore generates a key for a value object that holds a `decimal`, `float64`, `bytes` or `json`, also when that
value is nested. The key is the list of its fields:

```kotlin
val AMOUNTS_UNIQUE_ITEMS = UniqueItems<Amount> { listOf(it.value, it.currency) }
```

**A type that can hold itself**, such as a `Node` with a `next: Node`, gets a private function `key`. That function
works at any depth.

**Inside a value object**, an entity compares as it is and not by its identity.

**Unions have no key yet.** A list with `uniqueItems` is rejected with `RIALTO-G007` if its elements hold a union with a
`decimal`, `bytes` or `json`. The key would need a `when` over the variants. A union with a `float64` is accepted, but
sees `0.0` and `-0.0` as two values.

**In the code:** `UniqueKeys` writes the keys.

## How does a pattern become a Java pattern?

A `pattern` in a contract is a regular expression of ECMA-262, the standard behind JavaScript. Kotlin uses
`java.util.regex`, where some parts mean something else. Fabrio translates those parts (K2.6):

| In the contract | Why it changes | In Kotlin |
|---|---|---|
| `$` | Java also matches it before a last line break | `\z` |
| `.` and `\s` | Java matches other characters | The characters of ECMA-262 |
| `\v` | Java matches every vertical space | Only the vertical tab |
| `\cj` | Java only knows the upper case letter | `\cJ` |
| `[` and `&` inside a class | Java gives them a special meaning | The same character, escaped |

Some patterns have no faithful translation, such as one with `\p{L}`. Fabrio rejects these with `RIALTO-G007`, because
an almost equal pattern would accept other values than the contract.

**In the code:** `EcmaPattern` has the translation, and its KDoc lists everything that it rejects.

## What can Fabrio not generate yet?

`DomainSupportCheck` rejects a type when the generated class would ignore a part of it. It is better to stop than to
generate a class that breaks its contract. All these cases are `RIALTO-G007`, and the check reports every reason at
once.

**On a property:**

- `format`, `default`, `maxSize`, `mediaTypes`, `requiredWhen`, `absentWhen`, `minimumOf` or `maximumOf`.
- A `pattern` without a faithful translation.
- A collection or map of `decimal(p,s)`.
- A `relation: reference` to an entity whose identity is not exactly one property.
- `uniqueItems` on elements that hold a union with a `decimal`, `bytes` or `json`.

**On a type:**

- An enum with members that give no Kotlin name, or give the same one, such as `a-b` and `a_b`.
- An extensible enum with a member `other`, because `Other` holds the unknown values.
- An enum with a member `companion`. This will always be rejected, because the companion object holds `of(wire)`.
- An invariant that is not the name of a Kotlin function, such as `com.example.Check`.

## How does a name become a Kotlin name?

A contract and an OpenAPI document allow names that Kotlin does not. Fabrio turns every name and text into valid Kotlin,
or rejects it. The same rules hold for the domain classes, the mappers and the property constants.

| Name or text | What Fabrio writes |
|---|---|
| A keyword of Kotlin, such as `object` | The name between backticks |
| A name with other characters, such as `$schema` | The name between backticks |
| A name of underscores alone, which Kotlin reserves | The name between backticks |
| A text with `\`, `"`, `$`, a line break or another control character | A string literal with those characters escaped |
| A description with `/*` or `*/` | KDoc with `&#47;` for the slash, so that the comment does not end early |

**A member of an enum** becomes a constant in Pascal case. Every other character than a letter or digit starts a new
word, so `in-transit` becomes `InTransit`.

A constant in upper case, such as those of the wire models, can also need backticks. This happens when a name has no
letter or digit that a constant can use, such as `-` or `é`.

**An enum inside a schema** gets the class `<Model>.<Property>Enum`. If that is no name in Kotlin, the mapper writes it
between backticks. The class is in Pascal case with every `propertyNaming`, such as `DollarTypeEnum` for `$type`.

### What if a property has the name of a package?

A property `dev` hides the package `dev`. In an expression, `dev.buijs.fabrio…` would then read that property. The
generated file avoids this by importing the function under another name:

```kotlin
import dev.buijs.fabrio.mapping.requireMapped as dev_buijs_fabrio_mapping_requireMapped
```

If the file already uses that name, a number comes after it, such as `dev_example_Tag2`.

**Every name in scope counts.** In a mapper, these are all properties of the wire model and the domain class, also those
that the mapping ignores or does not name. The local variables of the mapper count too, such as `index2` and `key3` in
nested collections.

### What if two names become the same?

Two different names in an OpenAPI document can give one name in Kotlin. `WireNameCheck` rejects that with `RIALTO-G012`,
and the message has both names.

| In every schema | Example |
|---|---|
| Two schemas with one class | `order-item` and `order_item` |
| A schema whose class is no name in Kotlin | `1thing` |
| Two properties with one constant | `statusCode` and `status_code` |

| In a schema with a mapping | Example |
|---|---|
| Two properties with one Kotlin name | `line1` and `line_1` |
| Two properties with one class for their inline enums | `sent-at` and `sent_at`, with `propertyNaming=original` |
| A property that gives no Kotlin name | `a/b`, with `propertyNaming=original` |
| Two values of an enum with one constant | `in-review` and `in_review` |

You can give a property another Kotlin name with the option `nameMappings`
([Which name does a property get?](mapping.md#which-name-does-a-property-get)). For a schema that comes in slice 2.

**In the code:** `Naming.kt` has the rules for names and texts, `FileNames` makes the aliases, and `MapperLocals` names
the local variables of a mapper.
