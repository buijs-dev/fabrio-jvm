# Changelog

## [Unreleased]

### Slice 1: domain and mapping

- The public API of `fabrio-codegen` is the package `dev.buijs.fabrio.codegen.api`, and everything else is `internal`.
  `FabrioPipeline(options).run(contract)` replaces `Pipeline.fabrio(options).run(contract)`. The contributions of a run
  are no longer public. The build checks the API against `fabrio-codegen/api/fabrio-codegen.api`.
- `FabrioOptions` holds what a build sets for its API sources as `ApiSettings`, in which every option may be absent.
  `api` holds for every source, and `apiOverrides`, which was `apis`, for one source. Fabrio merges the two per option.
  Before, only `FabrioOptions.of` did that, and options made without it lost the values for every source. `ApiOptions`
  and the function `api(source)`, now `apiFor(source)`, are `internal`. The keys that a build writes are the same.
- `FabrioPipeline.run` takes the `ValidContract` of rialto-core instead of the path of a contract. Fabrio no longer
  validates the contract itself. The caller does that with `ContractValidator.validate`, and reports its errors and
  warnings. `ContractLoadException` and `PipelineResult.warnings` are therefore gone.
- `FabrioPipeline.run` no longer throws for a mistake in the options of the build, but reports it as `RIALTO-G014`. That is
  an API source that the contract does not have, an OpenAPI source without packages, a package that is no valid name, or
  a type index that cannot be read. Such a diagnostic has no place in the contract, so `GenerationDiagnostic.location`
  may be `null`. An exception of `run` now always means a bug in Fabrio or rialto-core.
- The public API of `fabrio-foundation` is the package `dev.buijs.fabrio.validation.api`, which was
  `dev.buijs.fabrio.validation`. Generated domain classes and invariants of your own use it. `Constraint.code` and
  `Constraint.isSatisfiedBy` are `internal`, because only `Constraints.check` needs them.
- A generated `<Model>Mappings` reports a missing required value of a replacing update with the `ValidationException` and
  `FieldError` of `dev.buijs.fabrio.validation.api`, as the domain classes do. The path of the error is the name of the
  property, such as `name`, and no longer the JSON pointer `#/name`.
- Each profile puts its checks, passes and emitters together in a `Feature`. A `RIALTO-G002` is therefore reported by
  `mapping.capabilities`, which was `pipeline.capabilities`.
- A time of day is the contract scalar `localTime`, as rialto-spec now names it, a `java.time.LocalTime`. A wire
  `string` with `format: time-local` is a `LocalTime`, and one with `format: date-time-local` a `LocalDateTime`:
  the formats of the OpenAPI registry without an offset, which correspond to `localTime` and `localDateTime` (M3.13).
  `format: time` has an offset, and stays a `String`. The compile test of the conversions has the new pairs.
- `uniqueItems` compares as JSON does (D3.8): `ByteArray`s by their content, NaN and the infinities apart from null
  and from each other, a `BigInteger` by its value, and a value object with a `decimal`, `float64`, `bytes` or `json` by a
  generated key of its fields, so that `1` and `1.0` are equal also inside an object, at any depth of one that holds
  itself. Elements that hold a union with a `decimal`, `bytes` or `json` are `RIALTO-G007` for now.
- The constraints of a number hold for every `BigDecimal`, also one such as `100E+2147483647`, whose scale without its
  trailing zeros is outside an `Int`; the check failed with an `ArithmeticException`.
- `fabrio-codegen` generates the mapping between the OpenAPI wire models and the domain classes:
  - `<modelPackage>.properties.<Schema>Properties`: a constant per property of each OpenAPI schema, for
    `@RestProperty`.
  - `<modelPackage>.mapper.<Model>Mappers`: an extension function per direction of each mapping in the contract,
    for entities, value objects, projections, unions (by variant) and the commands of shapes (`Create<Type>Command`,
    and `Update<Type>` with `PatchField`s), and the interface `<Model>Mapping` of the custom mappings.
  - `<domainPackage>.<Model>Mappings`: the `@Singleton` that implements `<Model>Mapping`, with an injected
    `<Model>CustomMapping`, which the application implements for the properties the contract marks `custom`.
- A scalar or enum of an entity that differs from the wire converts in the mapper, as in a value: by the table of
  M3.13 and by the `members` of the mapping (M3.1, M3.5). It went through an injected `TypeConverter` before, which
  ignored `members`, `fallback` and `unknown: keep`.
- Names and texts of the contract and the spec give valid Kotlin, or are rejected: a property named after a hard keyword
  (`object`, `in`) is between backticks in the domain classes and the mappers, every string literal escapes quotes,
  dollars, line breaks and other control characters, and a description with `*/` or `/*` keeps its KDoc closed. An enum
  member `companion` is
  `RIALTO-G007`: the companion object that holds `of(wire)` has that name. A property named after a package, such as `dev`, no longer hides it, also when the
  mapping ignores it or does not name it.
- The options `propertyNaming` (`camelCase`, `snake_case` or `original`) and `nameMappings` decide the Kotlin name of a
  property of an OpenAPI schema, for every source or for one. By default a name is in camel case by the rules of OpenAPI
  Generator: `address.city` is `addressCity`, and `$type` is `dollarType`.
- `RIALTO-G012`: names of an OpenAPI document that give one name in Kotlin, or none, such as the schemas `order-item`
  and `order_item`. One of two constants was left out, or the code did not compile.
- `RIALTO-G013`: variants of a union that a mapper cannot tell apart: one that two unions give another discriminator
  value toward the wire, where the last value was written for both, and two values of one schema that give two variants
  toward the domain, where the first variant was made for both. So is a variant that maps toward the wire while its
  unions, none of which does, give it more than one value.
- The mapper of a union variant always writes its discriminator, also when the union maps toward the domain only or has
  no mapping (M2.8, M3.10); it was `null`.
- The `members`, `fallback` and `unknown: keep` of an enum hold against `json` and a wire schema without a `type` too,
  and without them the enum is its text there (M3.5, M3.13). `json` got the Kotlin enum of the wire model, and an untyped
  wire property that of the domain. A value class and the keys of a map are their text there as well.
- An external converter of each element between two sides without elements of one kind, such as a list and a map, is
  `RIALTO-G009`: only `scope: whole` converts it (M3.9). It did not compile, or failed with a `ClassCastException`; an
  explicit `scope: element` on one value was taken as `whole`. With `json` it now holds per element of a list or map.
- With `unknown: keep` a member of an extensible enum that the mapping does not name goes to the wire as its text in the
  contract (M3.5); it failed. A mapping in both directions that reads that text as another member is `RIALTO-G009`.
- An enum maps to a `string` with a `format` that has a class of its own, such as `date`, `uuid` or `uri`, and so does the
  discriminator of a union variant (M3.1, M3.13). The mapper compared that class with text, which did not compile. A
  declared text that does not have the format is `RIALTO-G009`, and so are two texts of one value that give different
  members toward the domain. A `uuid` must be written in full: `100000000-0-0-0-0` was read as the UUID of only zeros.
  A `uri` must start with a scheme, such as `https:` or `urn:`. A relative reference such as `../pending` was accepted.
- A member that `unknown: keep` sends to a `string` with such a `format` is compared by its value with the `members` of a
  mapping in both directions. For example, a `uuid` in upper case came back as the member of the same `uuid` in lower
  case. That is `RIALTO-G009` now.
- The alias of an import in a generated file is free in that file. A property with the name of the alias, such as
  `index2_model_Item_StateEnum`, hid the class, and the mapper did not compile.
- The inline enum of a property whose name is no name in Kotlin, such as a discriminator `$type`, is named between
  backticks. The mapper did not compile.
- A package named after a local of a nested collection, such as `index2` or `key3`, is no longer hidden by that local.
- An array or map of the wire inside another maps to and from `json`, such as an array of maps against a `list<json>`,
  which did not compile, and a failure names the whole path, such as `rows[2][a]`, not only the innermost index (M4.4).
- A property or enum value of an OpenAPI document without a letter or digit for its constant, such as `-` or `é`, gives a
  constant between backticks, `` `_` ``; it did not compile, also for a schema that no mapping names.
- A value class that wraps `json` holds a model of the wire, as `json` does (M3.13); it was `RIALTO-G010`.
- A mapping in one direction keeps every pair of `members` and `variants` it declares, also when two values of the source
  give one of the target (M3.5, M3.10). Only the last was mapped, and another failed or got the fallback.
- `RIALTO-G011`: models that hold each other while one has a mapping of its own (`custom`, a replace or a list of
  identities).
- The wire models are read as the mapping checks read the schemas, through `Schema` of `rialto-core` (M2.8):
  a nested model behind the only schema of an `allOf`, as OpenAPI 3.0 writes a reference with keywords next to it,
  also as the elements of an array, maps through its own mapper; it was `kotlin.Any`. A property that the schemas of
  an `allOf` declare again is one property, with what all of them admit, and in OpenAPI 3.0 the keywords next to a
  `$ref` do not count. With `nullable: true` next to that `allOf` the model is nullable (M2.8).
- A `map<K, V>` maps to an `object` with `additionalProperties` (M3.13, M4.5): key by key through its string form,
  read guarded toward the domain, and value by value as an element, a failure naming its key. Two wire keys of one
  domain key are rejected unless the mapping declares `onDuplicate: keepFirst`. It was cast unchecked toward the
  domain, and passed on as it was toward the wire. The runtime needs `requireDistinctKeys`, `Converters.stringToInt`
  and `Converters.intToString`.
- Unions: the mappers of a union are `internal`, as the other mappers are, so an `internal` domain union compiles. A
  variant with custom mappings makes the union take the interface of that variant, `<Union>Mapping`, and pass it on,
  also from a model that holds the union, with `<Union>Mappings` delegating to the variants. A variant without
  properties maps through its own mapper toward the wire, which sets its discriminator; it was the wire model without
  one. A second mapping of the same union and schema is `RIALTO-G008`; it made the pipeline write the file twice and
  crash.
- A list or set whose elements may be null (`list<T?>`, or wire `items` that admit null) maps them as such: a null
  element stays null toward an element that may be null, and fails with its index toward one that may not (M3.2,
  M4.4); an external converter with `nulls: pass` takes the null itself (M3.9). The mapper called a nested mapper
  on a null element, which did not compile.
- A failing element of a collection is reported with its index, such as `lines[3]` (M4.4, M5.2); a list whose elements
  cannot fail is mapped as before.
- In a patch, a plain wire property toward a field that is not nullable fails when its conversion gives null, such
  as an external converter that returns null (M3.2); it was set as `PatchField.Value(null)`, which clears the field.
- An external converter is called by its declared null and scope policy (M3.9): without `nulls: pass` a null stays
  null and the converter is not called, and with `scope: whole` a collection is converted at once. A converter of each
  element is called also for `json` and for a wire property without a type. The accepted
  shapes of `convert` are in `docs/internals/mapping.md` (M3.7).
- A present null toward a property that is not nullable fails, also in a patch (M3.2, M3.4); it never becomes an
  empty collection. A list mapped to a set rejects a duplicate unless the mapping declares `onDuplicate: keepFirst`
  (M4.5).
- The new option `domainPackage` names the package of the domain code Fabrio generates, such as the commands and
  `<Model>Mappings`. Without it, Fabrio generates no mappers.
- The new option `typeIndex` names the type index that `rialtoExport` writes next to the exported contract
  (`build/rialto/contract.jvm.json`): the domain is authored (code-first), and Fabrio takes the class of each type
  and shape, and the constant of each enum member, from there. A class or member the index lacks is
  `RIALTO-G006`. Fabrio reads it with `TypeIndex` of `rialto-core`, the same model `rialto-export` writes it with.
- An enum maps by how the type index declares it: an `enum class` by the name of its constant, a sealed enum by the
  class of each member (`is` toward the wire), and with `unknown: keep` an unknown wire string in its holder; a
  generated enum through `other(wire)`, as its holder has an `internal` constructor and `of(wire)` gives a member for
  the name of one.
- `RIALTO-G006`: a union of value objects without `domainPackage` is rejected, because then there is no domain to
  give it a type.
- A schema may map to more than one contract type, such as an entity and its projection: each pair gets
  `<Model>To<Type>Mappers`. A second mapping of the same pair is `RIALTO-G008`, instead of being left out.
- The identities a command links as a set follow the duplicate policy; a value object without properties maps as an
  object; and toward the wire an optional property the domain lacks stays absent. Each of these generated
  code that did not compile.
- Every pair of the table of conversions of M3.13 maps without a `converter`, in each direction: text to and from
  `UUID`, `URI`, the date and time classes, `ByteArray` (base64), `Long` and `BigDecimal`, and numbers between
  `Int`, `Long`, `BigDecimal` and `Double`. Each goes through the runtime converter `Converters.<from>To<To>`, which is
  guarded toward the class that holds less, such as `stringToUri` or `bigDecimalToInt` (M3.4). `json` and a schema
  without a type take any value. A pair outside the table no longer passes unconverted into code that does not
  compile: Rialto rejects it (`RIALTO-P052`). `docs/internals/mapping.md` lists the class of each form (M3.1), and the
  compile test compiles every pair of the table.
- An `integer` without a format is a `Long` on the wire, and only `format: int32` an `Int`, so an `int64` on such a
  schema no longer narrows to an `Int` toward the wire. The inputs of the reference declare `format: int32` where
  their output has an `Int`.
- Kover now checks that the tests reach every line and every branch of `fabrio-codegen`.
- What Fabrio does not generate yet is rejected before any pass runs, instead of being left out or generating code
  that does not compile:
  - `RIALTO-G002`: a capability of the mapping profile that no pass implements, such as a path key
    (`mapping.nested.path`, M2.10), and a reference sent `as: [identity, command]` (`lifecycle.reference-or-create`,
    L1.7).
  - `RIALTO-G009`: a mapping of two schemas, a mapping of a type or shape with a `binary` property, and a mapping
    of a value object with `wraps` to a schema, which generated `q.Label` for a value class; and a mapping that leaves
    a field of the domain class without a value.
  - `RIALTO-G010`: a nested model whose mapper Fabrio does not generate in a direction its parent maps: an entity, or
    a union of entities, toward the domain; or, in either direction, one of which the domain holds the identity
    (`relation: reference`). A union in a list, set or map does map. Before, a union of entities in a value
    generated a call toward the domain to a function that did not exist.
- Rialto now rejects a nested value or a union variant without a mapping of its own (M3.10, M4.1, `RIALTO-P050`,
  `RIALTO-P052`), so Fabrio no longer checks that itself. A union of entities mapped toward the domain only gives no
  file, as an entity does. The reference input `reference-or-create` maps `Score` with a mapping of its own.
- A wire property maps to the contract property that the mapping names for it (M2.11), and by the name in the schema, such
  as `order_note`. Equal names map nothing, also not for a discriminator that an authored variant holds. A union mapped only toward the domain leaves out the variants without a wire
  value. A union mapped from the contract toward a schema, and one without a discriminator mapping, map by variant.
- Contract-first, with `domainPackage` and no `typeIndex`: `fabrio-codegen` generates the domain classes,
  `<domainPackage>.<Type>`. An entity, value object or projection is a `data class`, a single-value object a
  `@JvmInline value class`, a closed enum an `enum class` with `wire` and `of(wire)` (null for a value that is no
  member), an extensible enum a sealed interface with a `data object` per member and `Other`, and a union a sealed
  interface that its variants implement. The discriminator is only on the wire, not in these classes. A `relation: reference` holds the identity.
  - A value object, entity or projection checks its declarative constraints on construction and throws a
    `ValidationException` with a `FieldError` per failure; then it calls its authored invariant,
    `<Type>Invariants.<name>(this)`.
  - A `pattern` is translated from ECMA-262 to `java.util.regex`, or rejected when it cannot be (K2.6). `\v` and
    `\cj` mean the same as in ECMA-262.
  - `RIALTO-G007` rejects what the classes do not keep yet, such as `format`, `default`, `requiredWhen` and
    `minimumOf`.
- The `members`, `fallback` and `unknown: keep` of a mapping hold for each element of a list or set and each value of a
  map (M3.5); a test now covers this. `fabrio-codegen` reads the direction, the converter policies and the duplicate
  policy of a mapping as the enums that `rialto-core` now has for them.
- An enum class whose constants have other names than its members, such as `InTransit` for `in-transit`, maps
  through a table of its members instead of by name, as does a wire enum whose constants differ from its values.
- A `relation: reference` maps as the identity its class holds. An authored class that holds the entity sends its
  identity.
- `FabrioOptions` fails for a `typeIndex` without `domainPackage`, and the pipeline for options of an API source that
  the contract does not have. `Pipeline.fabrio` moved to the package `dev.buijs.fabrio.codegen`.
- A compile test compiles the generated files of `contract-domain` and the example applications with the Kotlin
  compiler, against `fabrio-foundation` and stubs of the runtime modules of later slices. It found the expected wire
  models of the example applications still admitting null for `serviceCodes`; they were changed by hand.
- `fabrio-foundation`, the first runtime module: `Constraints`, `FieldError` and `ValidationException` in
  `dev.buijs.fabrio.validation`, which the generated domain classes call. `multipleOf` and `precision` do not write
  out a number such as `1E+10000000`. The errors of a `ValidationException` and the path of a `FieldError` are copies
  that cannot be changed, also not by Java code through the getters. A `FieldError` is no `data class`, so it has no
  `copy` and no destructuring. Read `error.path` and `error.code` instead of `val (path, code) = error`.
  Each constraint is a class nested in `Constraint` or `NumberConstraint`, such as `Constraint.MaxLength` or
  `NumberConstraint.Minimum`, that `Constraints.check` takes with the property and its value. A generated class holds
  its constraints as constants in its companion object, so it makes each of them once. A bound that is not a decimal, or
  a `multipleOf` that is not above `0`, fails with an `IllegalArgumentException` when the constraint is created.
  `Constraint` is sealed, so a rule of your own belongs in an invariant.

### Slice 0: foundation

- `fabrio-bom`: aligns the versions of all published Fabrio modules.
- `fabrio-codegen`: the new code generator, built around an intermediate representation.
  - `ContractFrontend.load` reads a contract (format 1.0.0, also over several files) into a `ContractIr`
    with every reference resolved. An invalid contract throws a `ContractLoadException` with its
    diagnostics.
  - `Pipeline` runs a contract through checks, passes and emitters and returns a `PipelineResult` with the
    generated files. A `Check` rejects a contract Fabrio cannot generate; every check runs, so a rejected
    contract comes back with all its errors, each a `GenerationDiagnostic` with the check and the file and
    line of the contract element, also in a fragment. After an error of a check no pass runs; after an error
    of a pass no later pass runs. A rejected run produces no files.
  - Extension points: `Check`, `Pass`, `Emitter` and `Contributions` (typed, keyed by `ContributionKey`).
  - `FabrioOptions` reads the generator options (packages, name suffixes and base path per API source,
    `contractPackage`, `columnsPackage`, authored sources); `Pipeline.fabrio(options)` builds Fabrio's
    pipeline with them. It had no passes or emitters yet, so it generated nothing.
