# Mapping

A mapper turns the model that goes over HTTP into your domain class, and back. Fabrio generates the mappers from the
`mappings` of a contract. This page explains what they do with each kind of value and why, for a developer who works on
the package `dev.buijs.fabrio.codegen.mapping`.

The rules themselves are in the
[mapping profile](https://github.com/buijs-dev/rialto-spec/blob/develop/spec/profiles/mapping.md) of Rialto. Every
`RIALTO-G…` code on this page is also in [Diagnostics](../diagnostics.md), with how to fix it. A `RIALTO-P…` code comes
from Rialto, which rejects the contract before Fabrio sees it.

Two words come back all the time:

- **The wire** is the JSON of the API. Its classes are the *wire models*, one for each OpenAPI schema.
- **The domain** is your own model. Its classes are the *domain classes*, one for each type of the contract.

## What does Fabrio generate for a mapping?

Fabrio generates one extension function for each direction. This is the contract that the first part of this page uses:

```yaml
types:
  Status: {kind: enum, members: [in-transit, delivered], extensible: true}
  Parcel:
    kind: value
    properties:
      note: {type: string}
      status: {type: Status}
      weight: {type: "decimal(8,3)"}
      tags: {type: "set<string>"}
mappings:
  - source: api#/components/schemas/Parcel
    target: Parcel
    direction: both
    properties:
      note: {source: order_note}
      status:
        source: status
        members: {in-transit: in-transit, done: delivered}
        unknown: keep
      weight: {source: weight}
      tags: {source: tags}
```

This gives two functions in `ParcelMappers.kt`. They are shortened here, because the generated code writes every name in
full:

```kotlin
internal fun Parcel.toParcel(): api.model.Parcel

internal fun api.model.Parcel.toParcel(): Parcel =
    Parcel(
        note = requireMapped(this.orderNote, "Parcel.order_note (mapping Parcel -> Parcel, toTarget)"),
        status = when (…) { "in-transit" -> InTransit; "done" -> Delivered; else -> Status.other(value) },
        weight = Converters.stringToBigDecimal(…),
        tags = requireDistinct(…),
    )
```

**A failure says where it happened.** The text names the property, the mapping and the direction (M5.2). For example, a
weight of `heavy` gives `Parcel.weight (mapping Parcel -> Parcel, toTarget)`.

These are the files that a mapping can give:

| File | When | What is in it |
|---|---|---|
| `<Model>Mappers.kt` | Always | The functions, and the interface `<Model>Mapping` if the mapping needs one |
| `<Model>Mappings.kt` | With custom mappings | The `@Singleton` that implements `<Model>Mapping` |
| `<Model>CustomMapping.kt` | With `custom: true` | The interface that you implement |

**One schema can map to several types.** An example is an entity and a projection of it. Each pair then has its own
mapper, and the files and interfaces start with `<Model>To<Type>`. A nested model uses the mapper of the class that its
field holds.

**One pair maps once.** A second mapping of the same schema and type would compete with the first (M1.2). Fabrio rejects
it with `RIALTO-G008`. One mapping can cover both directions.

**In the code:** `MapperPass` collects everything, `MapperEmitter` writes the functions, and `MappingsEmitter` writes
the other two files.

## In which directions does a type map?

A type maps in the direction that its mapping declares, as far as Fabrio supports that direction.

| Contract type | Toward the wire | Toward the domain |
|---|---|---|
| Value object, projection | Yes | Yes |
| Entity | Yes | No |
| Union without entities | Yes | Yes |
| Union with an entity | Yes | No |
| Shape | No | Yes, to its command |

An entity never comes from the wire, because a request becomes a command and not an entity.

## Which name does a property get?

An OpenAPI document may use names that Kotlin does not have, such as `first-name` or `address.city`. The contract writes
such a name exactly as the document does (M2.12). The option `propertyNaming` decides the name in the wire model:

| In the document | `camelCase` (default) | `snake_case` | `original` |
|---|---|---|---|
| `created_at` | `createdAt` | `created_at` | `created_at` |
| `first-name` | `firstName` | `first_name` | `` `first-name` `` |
| `address.city` | `addressCity` | `address_city` | rejected (`RIALTO-G012`) |
| `$type` | `dollarType` | `dollar_type` | `` `$type` `` |
| `@id` | `atId` | `at_id` | `` `@id` `` |
| `2fa` | `_2fa` | `_2fa` | `` `2fa` `` |

**The default follows OpenAPI Generator.** A `.`, `-`, `/`, `:`, space or bracket separates two words. Any other
character gives its own name, so `$type` and `type` stay apart. There are two differences. OpenAPI Generator has no option
for another strategy, and it leaves a name in capitals, such as `ID`, as it is.

**`nameMappings` gives one property another name,** as the option of that name in OpenAPI Generator does:
`nameMappings=$type=kind,address.city=town`. It wins over `propertyNaming`, and also decides the constant and the inline
enum of the property. A name that no schema has is `RIALTO-G014`.

**Two properties never share a name.** Fabrio rejects them with `RIALTO-G012`. A name mapping solves that.

**In the code:** `WireNaming` makes the names, and `WireNameCheck` rejects the ones that do not work.

## Which wire property belongs to which field?

A field gets the wire property that the mapping names. An equal name maps nothing: Rialto rejects a mapping that leaves a
property unnamed (M2.11, `RIALTO-P025`). The name is the one in the OpenAPI document, such as `order_note`. The Kotlin
name `orderNote` of the wire model does not count.

The same holds for the discriminator of a variant. A class of your own can hold it as a value, and then the mapping names
it, such as `kind: {source: kind}`. Otherwise Fabrio rejects the mapping with `RIALTO-G009`. Rialto itself does not ask
for that entry (M2.11).

**A field that the mapping ignores.** What the field gets depends on the field:

| Field | What it gets |
|---|---|
| It may be null | `null` |
| It belongs to a patch | `Unset`, so that the patch does not change it |
| Any other field | Nothing. Fabrio rejects the mapping with `RIALTO-G009` |

An update that replaces the whole entity sets every field. It therefore needs a wire property for each field, also for
one that may be null.

**A wire property that the mapping ignores.** An optional property stays absent, because the wire model keeps its default.

**A type without properties** is an object in Kotlin (`data object`). Its mapper returns that object.

**A reference to an entity.** With `relation: reference`, the wire has the identity of the entity. A generated domain
class holds that identity too, so it maps like any other value.

A class that you wrote yourself can hold the whole entity instead. Toward the wire, the mapper then sends its identity.
Toward the domain, an identity is not enough to make an entity. Fabrio rejects that with `RIALTO-G009`, unless a
converter or a custom mapping makes the entity.

**A command can use another name for its field.** A single reference that is sent `as: identity` becomes the field
`customerId`, for example. The mapping names its property `customer`, not the field.

**In the code:** `Mapping.arguments` decides what each field gets.

## How does Fabrio read the OpenAPI document?

Fabrio reads each schema through the class `Schema` of rialto-core, as the validation does (M2.8). Both therefore see
the same properties.

- **Combined schemas.** `Schema` merges the properties of an `allOf` and of every `$ref`. The dialect of the document
  decides whether the keywords next to a `$ref` count.
- **References.** A `$ref` to an object or an enum gives the class of that schema. This is also the case when the `$ref`
  is the only schema of an `allOf`. A `$ref` to another schema, such as an array, gives the type of that schema.
- **Nullable references.** OpenAPI 3.0 writes a reference that may be null as an `allOf` of one schema with
  `nullable: true`. Fabrio reads that as a nullable model.

**In the code:** `WireModelReader` reads the schemas.

## Which Kotlin class does a value have?

The schema decides the class in the wire model, and the contract decides the class in the domain (M3.1).

| Wire schema | Kotlin class |
|---|---|
| `boolean` | `Boolean` |
| `integer` | `Long` |
| `integer` with `format: int32` | `Int` |
| `number` | `BigDecimal` |
| `number` with `format: float` or `double` | `Float` or `Double` |
| `string` | `String` |
| `string` with `format: uuid` | `UUID` |
| `string` with `format: date-time` | `OffsetDateTime` |
| `string` with `format: date` | `LocalDate` |
| `string` with `format: time-local` | `LocalTime` |
| `string` with `format: date-time-local` | `LocalDateTime` |
| `string` with `format: uri` | `URI` |
| `string` with any other format | `String` |
| `array` | `List` of its `items` |
| `object` with `additionalProperties` | `Map<String, V>` |
| A schema without a `type` | `Any` |

| Contract type | Kotlin class |
|---|---|
| `boolean` | `Boolean` |
| `int32`, `int64` | `Int`, `Long` |
| `decimal`, `decimal(p,s)` | `BigDecimal` |
| `float64` | `Double` |
| `string` | `String` |
| `uuid` | `UUID` |
| `date`, `localTime`, `localDateTime` | `LocalDate`, `LocalTime`, `LocalDateTime` |
| `instant`, `offsetDateTime`, `zonedDateTime` | `Instant`, `OffsetDateTime`, `ZonedDateTime` |
| `duration`, `period` | `Duration`, `Period` |
| `bytes` | `ByteArray` |
| `json` | `Any` |

**An `integer` without a format is a `Long`.** JSON does not limit how large an integer is, and Rialto lets it hold an
`int64` (M3.13). Only `format: int32` promises that the value fits in an `Int`.

**A `time` is a `String`.** The format `time` has an offset, as in `10:00:00Z`, and no type of the contract has that
form. Use `time-local` for a `localTime` and `date-time-local` for a `localDateTime`. Both come from the format registry
of OpenAPI.

**In the code:** `WireFormat` lists the formats with a class of their own. `KotlinTypes` has the classes of the
contract.

**A property can be absent or null.** The wire model must tell those apart.

An optional property, and one that may be null, is therefore a `Presence` of its class. Any other property holds the
value itself. It is still nullable in Kotlin, so that a missing value reaches the validation.

## How does a value go from one class to the other?

If both sides have the same class, the mapper passes the value on as it is. Otherwise it calls a runtime converter that
is named after the two classes, such as `Converters.stringToUri` or `Converters.bigDecimalToInt`.

Rialto decides which types correspond, in the table of M3.13. It rejects any other pair with `RIALTO-P052`. Fabrio
converts every pair of that table in both directions, so you never need a `converter` for one.

**Some conversions can fail.** They fail when the target class can hold less than the source class (M3.4):

- Text that must become something else, such as a `UUID`, an `OffsetDateTime` or a `ByteArray` in base64.
- A number that can be out of range or lose its fraction. Examples are `Long` to `Int`, `BigDecimal` to `Long`, and
  `Double` to or from `BigDecimal`.

**Other conversions always work.** Examples are `Int` to `Long`, `Long` to `BigDecimal`, `Instant` to `OffsetDateTime`
and back, and any class to text.

**A value object that wraps a scalar** (`wraps`) converts as the scalar inside it. One that wraps `json` is therefore
`json` too, also when the wire has a model there.

**`json` and a schema without a type** take any value. In the other direction, the value must already have the class of
the other side, or the mapping fails.

### What comes first?

A mapping can say more about a value than its two classes do. The mapper looks at these rules in this order:

1. The `converter` that the mapping declares.
2. The form of the value in the contract, which is a wrapped scalar, the identity of an entity, or an enum.
3. The two classes, as described above.

The order matters for `json`. An enum that maps to `json` still follows its `members`, although `json` would take any
value.

**In the code:** `Conversion` writes the expression for a value. `ScalarConversions` knows which converters can fail.

## What happens to null?

A null stays null if the target may be null. Otherwise the mapping fails, and the value never silently becomes an empty
list or a default (M3.2, M3.4).

**In a patch**, an absent property and a null are different things:

| On the wire | In the patch |
|---|---|
| The property is absent | `Unset`, so the field does not change |
| The property is null, and the field may be null | The field becomes null |
| The property is null, and the field may not be null | The mapping fails |

## How does an enum map?

An enum maps by the `members` of its mapping. Each pair has a value of the `source` first and a value of the `target`
second (M3.5). In the example at the top of this page, the schema is the source. The value on the wire therefore comes
first:

```yaml
members: {in-transit: in-transit, done: delivered}
```

If `Parcel` is the source and the schema is the target, the order is the other way round:

```yaml
members: {in-transit: in-transit, delivered: done}
```

The `direction` of the mapping does not change this order. If you mix up the two sides, Rialto rejects the names that a
side does not have with `RIALTO-P050`.

**Equal names do not count as a pair.** Rialto wants you to write `in-transit: in-transit` as well, and rejects a value
without a counterpart with `RIALTO-P050`.

**An enum is text on the wire.** Rialto rejects an enum that maps to a number with `RIALTO-P052` (M3.13). Such a mapping
needs a `converter` or `custom: true`.

### What does the generated code look like?

That depends on how the enum is declared in Kotlin:

| Enum in the domain | Toward the wire | Toward the domain |
|---|---|---|
| An `enum class` with equal names on both sides, and no `fallback` | By name, through `Converters.enumByName` | By name, through `Converters.enumByName` |
| Any other `enum class` | A `when` over the names of the constants | A `when` over the wire values |
| A sealed type with an object or Java record per member | A `when` with `is` | A `when` over the wire values |

The first row needs the same name everywhere, and an enum on the wire. The wire value and the constant of the domain
must be exactly equal. The constant of the wire model may only differ in upper and lower case. `InTransit` for
`in-transit` therefore uses the second row, and so does an enum with two constants that only differ in case.

### What happens to a value that the mapping does not name?

You choose that in the mapping. Rialto asks for a choice whenever a value can come in without a counterpart, for example
because the schema is a plain `string`.

- **`fallback`** replaces the value with a fixed member. With `fallback: delivered`, an unknown `lost` becomes
  `Delivered`. A fallback only works in the direction of the target of the mapping (M3.5).
- **`unknown: keep`** keeps the value. This needs an enum that can hold other values, such as an extensible one.

With `unknown: keep`, the example at the top of this page gives:

| On the wire | In the domain |
|---|---|
| `in-transit` | `Status.InTransit` |
| `done` | `Status.Delivered` |
| `lost` | `Status.Other("lost")` |

An unknown value goes back to the wire unchanged, so `lost` stays `lost`.

**A member that the mapping does not name** goes to the wire as its own text in the contract, with `unknown: keep`. The
other way round, that text is still unknown to the mapping. It becomes `Other`, even though the contract has a member
with that name.

**A member can come back as another member.** Suppose that `Status` also has a member `done`, which the mapping does not
name. Fabrio sends it as its own text, `done`. On the way back, the mapping reads that text as `delivered`.

Fabrio rejects such a mapping when it goes in both directions (`RIALTO-G009`). To fix it, name `done` in `members` too.

**How `Other` is made.** The constructor of a generated `Other` is `internal`, and the mappers can be in another module
than the domain. The mapper therefore calls `Status.other(wire)`. For an enum that you wrote yourself, the mapper calls
the constructor of its class for unknown values.

**In the code:** `Conversion.enum` writes the conversion, and `FieldSpec.misreadMembers` finds members that would come
back as another one.

### How does an enum map in a collection?

The `members`, `fallback` and `unknown: keep` hold for each element of a list or set, and for each value of a map
(M3.5). A value that fails is reported with its index or key.

### How does an enum map to a string with a format?

Fabrio compares the values and not the texts, because two texts can mean the same (M3.1, M3.13). For example,
`2026-01-01T00:00Z` and `2026-01-01T00:00:00Z` are the same `date-time`. Two date-times with a different offset are two
values, also when they are the same moment.

This holds for every format with a Kotlin class of its own, such as `date` and `uuid`. The mapper converts each text in
`members` to that class. It does the same with the discriminator of a union variant.

Rialto does not check these texts, so Fabrio does. It rejects a mapping with `RIALTO-G009` in these cases:

- **A text does not have the format**, such as `yesterday` for a `date-time`.
- **Two texts of one value give different members**, in the direction of the domain.
- **A member would come back as another member**, as described above. Here too, Fabrio compares the values.

Fabrio is stricter than Java for two formats:

- **A `uuid`** must be written in full, in upper or lower case. Java also accepts groups of another length, but silently
  drops the digits that do not fit.
- **A `uri`** must start with a scheme, such as `https:` or `urn:`. Java also accepts a relative reference, such as
  `../pending`. OpenAPI has the format `uri-reference` for that, which is a plain `String` in Kotlin.

The runtime converter must check the same for a text that is only known when the code runs. The real `Converters` come
in a later slice, and the stub of the compile test already does this.

**In the code:** `MappingFormats.kt` has these checks.

### How does an enum map to `json`?

The rules of the mapping hold here too, also for a schema without a `type`. The value in the `json` is the text on the
wire, and never the Kotlin enum.

Without `members`, `fallback` or `unknown: keep`, the enum goes in and out as its own text. A value that is not text is
an error and not an unknown member, so it fails and gets no `fallback` (M3.4).

## How does a union map?

A union maps by its variant. The mapper looks which variant it has, and calls the mapper of that variant (M3.10).

```yaml
types:
  Dot: {kind: value, properties: {}}
  Box: {kind: value, properties: {size: {type: int32}}}
  Shape: {kind: union, discriminator: kind, variants: {dot: Dot, box: Box}}
mappings:
  - source: api#/components/schemas/Shape
    target: Shape
    direction: both
    variants: {point: dot, box: box}
```

As with `members`, each pair in `variants` has the value of the `source` first and that of the `target` second. Here,
`point` is the discriminator on the wire and `dot` the one in the contract.

The variants `Dot` and `Box` have mappings of their own, which are left out here. The generated code is:

```kotlin
internal fun api.model.Shape.toShape(): Shape =
    when (this) {
        is api.model.Dot -> Dot
        is api.model.Box -> this.toBox()
        else -> throw MappingException("Shape: unknown variant …")
    }

internal fun Shape.toShape(): api.model.Shape =
    when (this) {
        is Dot -> this.toDot()
        is Box -> this.toBox()
    }
```

**A variant without properties**, such as `Dot`, is an object in the domain. Toward the wire it still uses its own
mapper, because that mapper sets the discriminator.

**A mapping toward the domain only** can have a variant without a wire value. That variant never comes in, so it gets no
branch.

**A union can also be an element** of a list or set, or a value of a map.

### Which discriminator does a variant write?

The mapper of a variant always writes the discriminator, whatever the direction of its unions. The application may call
that mapper itself, outside a union (M2.8, M3.10).

The mapper takes the value from the first of these places that has one:

1. The unions that map toward the wire.
2. The unions that map toward the domain.
3. The OpenAPI document. This is the entry in `discriminator.mapping`, or else the name of the schema.

The name of the schema counts in two cases. Either the union lists the schema in `oneOf` or `anyOf`, or the `allOf` of
the schema leads to the union.

**Your own value wins from the document.** If the mapping gives the discriminator property a value from a field, the
document does not replace it. The value of a mapped union does.

**A generated class has no discriminator.** If the mapping names it anyway, such as `type: {source: kind}`, the mapper
writes the value that the union of the contract gives the variant. If two unions give it another value, Fabrio rejects the
mapping with `RIALTO-G013`.

**In the code:** `Discriminators` finds the value.

### When can a mapper not tell variants apart?

A variant has one mapper, and that mapper does not know for which union it is called. Fabrio therefore rejects these
unions with `RIALTO-G013`:

- **Two unions want another value for one variant.** Both map toward the wire. One writes `dot` and the other `pt` for
  the same discriminator.
- **No union says which value to write.** The variant maps toward the wire, but its unions only map toward the domain
  and give it more than one value.
- **Two discriminator values share one schema** but give two variants in the domain. The mapper finds the variant by the
  class of the wire model, which is the same for both.

**Several values for one side are allowed.** In a mapping toward its target only, two values of the source may give the
same value of the target (M3.5, M3.10). This holds for variants and for the `members` of an enum. Fabrio keeps every
pair as the contract declares it.

**In the code:** `UnionConflicts` finds these cases.

## How does a nested model map?

A model inside another model maps through the mapper of its own mapping. Rialto requires that mapping in every direction
that the parent maps (`RIALTO-P050`, `RIALTO-P052`).

Fabrio does not generate a mapper for every such mapping. It rejects these models with `RIALTO-G010`:

- **An entity, or a union with an entity, toward the domain.** These only map toward the wire.
- **An entity of which the domain only has the identity** (`relation: reference`), while the wire has the whole entity.
  This holds in both directions (M3.13).

### Can two models hold each other?

Yes, and a model can also hold itself. There is one exception. If one of the two needs custom mappings, their interfaces
would have to extend each other. Kotlin does not allow that, so Fabrio rejects it with `RIALTO-G011`.

Fabrio counts three things as custom mappings here, which are `custom: true`, a replacing update, and a list of
identities.

**In the code:** `MappingIndex` finds the mapper of each nested model before anything is written.

## How does a list or set map?

A list or set maps element by element. If an element fails, the message has its index, such as
`Tally.ids[1] (mapping Tally -> Tally, toTarget)` (M4.4, M5.2). A nested model is the exception. It fails in its own
mapper, which does not know the index.

**Duplicates.** A list that becomes a set may not have duplicates. The mapping fails, unless it declares
`onDuplicate: keepFirst` (M4.5). The same rule holds for a list of identities that a command holds as a set.

**Null elements.** A null stays null if the element of the target may be null, as in `list<T?>`. Otherwise the mapping
fails with the index (M3.2). A converter with `nulls: pass` gets the null itself.

**Collections in `json`.** Rialto has no list of lists, but `json` can hold one. An example is an array of maps that
maps to a `list<json>`. The mapper then checks every level, and a failure names the whole path, such as
`Item.rows[2][a]`.

## How does a map work?

A `map<K, V>` is an `object` with `additionalProperties` on the wire (M3.13). A `$ref` to such a schema is replaced by
the map itself, so it has no class of its own.

**Values** map in the same way as the elements of a list. A failure names the key, such as `Tally.byId[x]` (M4.4).

**Keys** are always text on the wire (K2.12). An enum key maps by its member names. A `uuid`, `date`, `int32` or `int64`
goes through a runtime converter, which can fail toward the domain. A key that is not a member of its enum always fails,
also if the enum is extensible.

**Duplicate keys.** Two keys on the wire can become one key in the domain. For example, `1` and `01` are the same
`int32`.

The mapping then fails, unless it declares `onDuplicate: keepFirst` (M4.5). Then the first key wins. Toward the wire,
different keys always stay different.

## How does a converter of my own work?

A `converter` names a Kotlin object for each direction, by its full name (M3.7). The mapper calls its function
`convert(value)`:

```kotlin
object ParseInstant {
    fun convert(value: String): Instant = Instant.parse(value)
}
```

If the function has another form, the generated code does not compile (M3.8).

Two settings decide how often `convert` is called and with what (M3.9):

| Setting | What `convert` gets | Example |
|---|---|---|
| `nulls: skip` (default) | Never a null. A null stays null | `fun convert(value: String): Instant` |
| `nulls: pass` | A null too, and it decides what the null becomes | `fun convert(value: String?): Instant?` |
| `scope: whole` | The whole value, once | `fun convert(value: List<String>): Set<Instant>` |
| `scope: element` | Each element or map value | `fun convert(value: String): Instant` |

**The default scope** is `element` for a collection and `whole` for any other value. A domain collection that is a
single value on the wire is converted whole. An example is a list that the API sends as one `string`. The same holds for
a `json` in the domain, also when the wire has a collection.

**With `scope: whole`** a converter may leave out elements, because it sees the whole collection.

**With `scope: element`** no element is ever dropped (M4.4). If the converter returns null, the element becomes null.
The mapping fails if the target does not allow that.

This scope needs the same kind of elements on both sides. That means two lists or sets, two maps, or one of these
against `json` or a schema without a type. Fabrio rejects anything else with `RIALTO-G009`, such as a list against a
map. Use `scope: whole` there.

**A null for a field that may not be null** fails the mapping, before or after the converter (M3.2).

**In the code:** `ConverterScope` decides how often a converter is called.

## How does a custom mapping work?

With `custom: true` on a property, you write the mapping of that property yourself. Fabrio generates an interface with
one function per direction, and calls your code from the mapper.

```kotlin
public interface BoxCustomMapping {
    fun sizeToDto(source: Box): Int
    fun sizeToTarget(source: api.model.Box): Int
}
```

You implement `BoxCustomMapping` as a bean. Fabrio generates `BoxMappings`, a `@Singleton` that calls it. The mapper
functions take that object as a parameter.

**Models that contain a custom mapping** take the parameter too. A model that holds `Box` has an interface that extends
`BoxMapping`, and passes it on. A union does the same for its variants. `MappingsEmitter` generates the class of the
union, which delegates to the classes of the variants.

**Fabrio writes some custom mappings itself.** These are the identities that a command links, and the fields of an
update that replaces the entity.

## What does a shape map to?

A shape maps to its command, and only toward the domain (L1):

| Shape | Command |
|---|---|
| `command: create` | `Create<Source>Command` |
| `command: update` | `Update<Source>` |
| Any other shape | The class of the shape itself |

An update is a patch, so its fields are `PatchField`s. There is one exception. If another shape sends it `as: command`,
it is the command of a child and has ordinary fields.

A field of a command converts like any other field. Scalars follow the table of M3.13, and enums follow their `members`
(M3.1, M3.5).

**In the code:** `MapperBuilder.command` finds the command and its fields.
