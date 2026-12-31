# Diagnostics

Fabrio rejects a contract when it cannot generate the right code for it. This page lists every error that Fabrio can
give, what causes it and how to fix it. It is for everyone who generates code with Fabrio.

An error has a code that starts with `RIALTO-G`, a message, and the file and line of the element in your contract. An
error in the options of the build (`RIALTO-G014`) has no file and line.

If a check finds an error, all other checks still run, so you see their errors at once. A rejected contract gives no
files.

Codes with another letter, such as `RIALTO-P050`, come from Rialto itself. They mean that the contract is not valid. See
the [diagnostics of rialto-jvm](https://github.com/buijs-dev/rialto-jvm/blob/develop/docs/diagnostics.md) for those.

| Code | What is wrong |
|---|---|
| [`RIALTO-G002`](#rialto-g002-a-capability-that-fabrio-does-not-generate) | The contract uses a capability that Fabrio does not generate yet |
| [`RIALTO-G006`](#rialto-g006-a-type-without-a-kotlin-class) | A type, shape or enum member has no Kotlin class |
| [`RIALTO-G007`](#rialto-g007-a-type-that-fabrio-cannot-generate-yet) | A generated domain class would ignore a part of its type |
| [`RIALTO-G008`](#rialto-g008-a-pair-that-is-mapped-twice) | Two mappings map the same schema and type |
| [`RIALTO-G009`](#rialto-g009-a-mapping-that-fabrio-cannot-generate) | Fabrio cannot generate a mapping |
| [`RIALTO-G010`](#rialto-g010-a-nested-model-without-a-mapper) | A model holds another model that Fabrio does not map |
| [`RIALTO-G011`](#rialto-g011-models-that-hold-each-other) | Models hold each other, and one needs a custom mapping |
| [`RIALTO-G012`](#rialto-g012-a-name-that-does-not-work-in-kotlin) | A name in an OpenAPI document gives no Kotlin name of its own |
| [`RIALTO-G013`](#rialto-g013-variants-that-look-the-same) | A mapper cannot tell the variants of a union apart |
| [`RIALTO-G014`](#rialto-g014-an-option-that-does-not-work) | An option of the build does not fit the contract, or Fabrio cannot use it |

## RIALTO-G002: a capability that Fabrio does not generate

The contract uses a part of Rialto that Fabrio does not support yet. Fabrio checks this for mappings, and only when
`domainPackage` is set. A part of another profile that Fabrio does not generate yet gives no error in most cases.

| Cause | How to fix it |
|---|---|
| A path as the key of a mapping, such as `address.city` (`mapping.nested.path`) | Map the nested model with a mapping of its own |
| `presence: <property>` on a property of a mapping (`mapping.presence`) | Use `custom: true` for that property |
| A reference that is sent `as: [identity, command]` (`lifecycle.reference-or-create`) | Choose one of the two forms |

## RIALTO-G006: a type without a Kotlin class

Fabrio needs the name of a Kotlin class and does not have it.

| Cause | How to fix it |
|---|---|
| The type index of a code-first build lacks a type, shape or enum member that a mapping needs | Add the class or member and run `rialtoExport` again |
| A class in the type index has no package | Give the class a package, because Kotlin cannot import it without one |
| A union of value objects in a build without `domainPackage` | Set `domainPackage` |

## RIALTO-G007: a type that Fabrio cannot generate yet

This error only occurs in a contract-first build. Fabrio could generate a class, but that class would not do everything
that the contract says.

The message names the property or type and the reason. An example is a property `mail` with a `format`.

[What can Fabrio not generate yet?](internals/domain-classes.md#what-can-fabrio-not-generate-yet) lists every case. You
can leave out that part of the contract, or write the domain classes yourself in a code-first build.

## RIALTO-G008: a pair that is mapped twice

Two mappings have the same schema and the same contract type. Remove one of them. If you need both directions, use one
mapping with `direction: both`.

A schema may map to several types, and a type to several schemas. Only the same pair may not occur twice.

## RIALTO-G009: a mapping that Fabrio cannot generate

The message says which mapping and field it is about.

| Cause | How to fix it |
|---|---|
| A field gets no value, because the mapping names no property of the schema for it | Name the wire property with `source`, make the field nullable, or use `custom: true` |
| The wire only has the identity, but your own class holds the whole entity | Use a `converter` or `custom: true` |
| A mapping between two schemas | Map each schema to a contract type |
| A type or shape with a `binary` property | Not possible yet |
| A mapping of a value object with `wraps` to a schema | Use the value object as a property of another type |
| A member of an enum would come back as another member | Name that member in `members` too |
| A text in `members`, or a discriminator, does not have the `format` of the schema | Correct the text |
| Two texts in `members` are the same value but give different members | Keep one of the two |
| A converter with `scope: element`, but the two sides do not have the same kind of elements | Use `scope: whole` |

[Mapping](internals/mapping.md#how-does-an-enum-map) explains the rules for enums with examples.

## RIALTO-G010: a nested model without a mapper

A model holds another model, but Fabrio does not generate a mapper for that other model in this direction.

| Cause | How to fix it |
|---|---|
| The model is an entity, or a union with an entity, and maps toward the domain | Map toward the wire only, or use a shape for the request |
| The wire has the whole entity, but the domain only its identity | Send only the identity, or use a `converter` or `custom: true` |

## RIALTO-G011: models that hold each other

Two or more models hold each other, and at least one of them has a custom mapping or holds a model that has one. That is
a property with `custom: true`, an update that replaces the entity, or a list of identities.

The custom mapping can also be in a model outside the group. Remove it, or make sure that the models no longer hold each
other. A model that only holds itself is no problem.

## RIALTO-G012: a name that does not work in Kotlin

A name in the OpenAPI document gives no valid name in Kotlin, or two names give the same one. For example, `order-item`
and `order_item` both give the class `OrderItem`.

For a property, choose another name with the option `nameMappings`, such as `nameMappings=line_1=lineOne`. Otherwise
change one of the names in the OpenAPI document.
[What if two names become the same?](internals/domain-classes.md#what-if-two-names-become-the-same) lists every case. A
way to choose the Kotlin name of a schema comes in slice 2.

## RIALTO-G013: variants that look the same

A mapper has to know which variant of a union it has, or which discriminator to write. In these cases it cannot know:

| Cause | How to fix it |
|---|---|
| Two unions toward the wire give one variant another discriminator value | Use the same value in both unions |
| A mapping names a discriminator of the contract for which two unions give another value | Map one of the unions toward the wire, or use the same value in both |
| A variant maps toward the wire, but no union toward the wire says which of several values to write | Map one of the unions toward the wire too |
| Two discriminator values have the same schema but give two variants | Give each variant a schema of its own |

## RIALTO-G014: an option that does not work

The mistake is in the options of the build and not in the contract. The message names the option, source or file.

| Cause | How to fix it |
|---|---|
| Options for an API source that the contract does not have, such as `shipmnt.modelPackage` | Correct the name of the source |
| An OpenAPI source has no `apiPackage` or `modelPackage` | Set both, for every source or for this one |
| A package is no valid name, such as `com..example` | Correct the package |
| `nameMappings` names a property that no schema has | Write the name exactly as the OpenAPI document does |
| The file of `typeIndex` does not exist or is not a type index | Run `rialtoExport`, or correct the path |

## Errors in the options themselves

Some options are wrong for every contract. They have no code and stop the build with a message, before Fabrio looks at
the contract:

- **An unknown option**, such as `apiPakage`.
- **A value that Fabrio cannot read**, such as `propertyNaming=camel` or a pair in `nameMappings` without `=`.
- **An option that needs another one.** For example, `typeIndex` needs a `domainPackage`.
