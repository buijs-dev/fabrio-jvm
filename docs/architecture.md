# Architecture

Fabrio JVM reads a Rialto contract and generates a Kotlin service from it. This page explains how the generator is
built, for a developer who works on Fabrio for the first time.

The details of each part have a page of their own:

| Page | What it explains |
|---|---|
| [Mapping](internals/mapping.md) | How values go between the wire models and the domain classes |
| [Domain classes](internals/domain-classes.md) | Which Kotlin classes Fabrio generates from the types of a contract |
| [Testing](internals/testing.md) | How we know that the generated code is right |
| [Diagnostics](diagnostics.md) | What each `RIALTO-G…` error means and how to fix it |

A reference such as `(M3.5)` points to a rule in the [Rialto specification](https://github.com/buijs-dev/rialto-spec).
You can follow the text without looking it up.

## How does a contract become code?

Rialto first validates the contract. The valid contract then goes through four steps. Each step only knows the result of
the steps before it.

```text
valid contract ──frontend──▶ ContractIr ──checks──▶ ──passes──▶ contributions ──emitters──▶ files
```

1. The **frontend** builds a typed model of the contract, the `ContractIr`.
2. The **checks** reject a contract that Fabrio cannot generate.
3. The **passes** work out what must be generated, and store that as contributions.
4. The **emitters** write the contributions as Kotlin files.

For example, take a contract with an enum `Status`:

- The frontend turns it into a `TypeIr.Enum`.
- A check rejects the enum if two of its members would get the same Kotlin name.
- A pass decides that it becomes an `enum class`, and what its constants are called.
- An emitter writes `Status.kt`.

`FabrioPipeline(options).run(contract)` runs these steps with everything that Fabrio has so far. Its input is the
`ValidContract` that `ContractValidator.validate` of rialto-core returns.

## Where is the code?

The generator is the module `fabrio-codegen`. Its packages start with `dev.buijs.fabrio.codegen`.

| Package | What is in it |
|---|---|
| `.api` | What others may use, which is `FabrioPipeline`, its options and its result |
| `.frontend` | Turns a contract into the IR |
| `.ir` | The IR itself |
| `.pipeline` | The interfaces of checks, passes and emitters, the features, the contributions and the run |
| `.types` | The Kotlin type of each contract type, the names of the domain classes, and what a class holds for a property |
| `.emit` | What emitters of Kotlin share, such as names, string literals, KDoc, imports and the license header |
| `.domain`, `.mapping` | One package per profile, with its checks, passes and emitters |

**Only `.api` is public.** Everything in the other packages is `internal`. The build checks this with the plugin
`fabrio-api`. It also keeps the public API in `fabrio-codegen/api/fabrio-codegen.api`, and fails when the API changes and
that file does not. Run `./gradlew updateKotlinAbi` after a change that you mean.

**Profiles do not know each other.** A profile may use `.pipeline`, `.types` and `.emit`, but not the package of another
profile. The domain classes and the mappers both use `.types`, so they agree on what a class looks like.

**Each profile describes itself.** The package of a profile has one function that returns its `Feature`, such as
`mappingFeature` in `MappingFeature.kt`. A `Feature` holds the checks, passes and emitters of the profile.

**The pipeline only knows features.** `FabrioPipeline.kt` lists the features, and the pipeline runs them. It first runs
the checks of all features, then all passes, and then all emitters.

**The layout of the code is not shared.** The emitters of the domain classes and the mappers each write their own.

**Runtime code is separate.** Generated code sometimes needs a class at runtime that belongs to no framework. Such a
class is in the module `fabrio-foundation`. An example is the validation of constraints in
`dev.buijs.fabrio.validation.api`. That module also has the plugin `fabrio-api`, because the code of an application
compiles against it.

## What is the IR?

The IR is the contract as typed Kotlin objects, with every reference already resolved. IR stands for intermediate
representation. `ContractFrontend.build(contract)` builds it.

For example, a contract can say that an operation is `api#/paths/~1parcels/get`. In the IR, that operation has a
`RestBinding` that holds the OpenAPI operation itself. A pass never has to look up a reference.

### What does it hold?

The IR has every section of contract format 1.0.0. These are the sources, types, shapes, operations, mappings, storage,
events, streams, subscriptions, views, navigation, errors and auth.

Each element keeps its rialto-core `declaration` and adds what it refers to:

| Element | What the IR adds |
|---|---|
| A named type | Its kind, such as entity or enum (`TypeRef.Named`) |
| An operation | The OpenAPI operation (`RestBinding`) |
| A storage | The SQL table (`TableRef`) |
| An event, a stream, or the dead letters of a subscription | The AsyncAPI channel (`DocumentRef`) |
| A scope or API key | The security scheme (`DocumentRef`) |
| A projection | The properties that its paths end in |
| A property of a shape | The property of the source type that it narrows |

**Other names stay names.** A stream holds the names of its events, and a view the names of its operations. Lookups such
as `ContractIr.event`, `operation` and `view` return the IR for such a name.

**The order is that of the contract.** Every map keeps it, so the same contract always gives the same files.

**Every element has a location.** The IR keeps the contract document. `ContractIr.locate(pointer)` returns the file and
line of an element, also when a fragment declares it.

### What are the rules for the IR?

- **Nothing in it is specific to Fabrio.** What Fabrio decides is a contribution, not a part of the IR.
- **Passes never change it.** This is only a convention, because the IR holds mutable objects of rialto-core and
  Jackson.
- **It reads no source code.** The generator only knows what the contract says.

### What happens to an invalid contract?

An invalid contract never reaches Fabrio. The caller validates it with `ContractValidator.validate` of rialto-core, which
only returns a `ValidContract` when there are no errors. The caller also reports the errors and warnings of that
validation.

For example, a contract with a type `Missing` that does not exist fails in rialto-core with a `RIALTO-K…` error. A valid
contract that Fabrio cannot generate is rejected by a check, with a `RIALTO-G…` error.

The frontend does not check anything a second time (K1.7). It looks up references through the same functions of
rialto-core as the validation, such as `Sources.element` and `Sources.table`. Both therefore read a reference the same
way.

If a lookup still fails, that is a gap in rialto-core and not a mistake of the author. It is therefore an
`IllegalStateException`.

**Fabrio does not read the sources itself.** They are part of the `ValidContract`, so the caller decides whether remote
sources may come from the network.

### Why is the IR in this repository?

The packages `.ir` and `.frontend` only depend on rialto-core, because a second generator on the JVM would need the same
IR. They stay in `fabrio-codegen` as long as the IR still changes with every slice.

They move to Rialto when a second JVM generator starts, or when the IR is stable after slice 3. The checks, passes,
emitters and options remain in Fabrio. A generator outside the JVM needs the IR in a form without Kotlin, which is the
generator protocol of slice 10.

**In the code:** `ContractResolver` looks up the sources. Every other section is built by an extension of it, in a file
named after its IR. For example, `TypeIrs.kt` builds what `TypeIr.kt` declares.

## What does a check do?

A check decides whether Fabrio can generate something. It reads the IR and reports an error when the answer is no.

A check calls `Reporter.report` with a severity, a stable code such as `RIALTO-G007`, a message and the JSON Pointer of
the element. Fabrio makes a `GenerationDiagnostic` of it, with the name of the check, the file and the line. A check
does not throw, because an exception means that Fabrio itself is broken (C5.11).

For a mistake in the options of the build, the check passes `null` as the pointer. The diagnostic then has no location.

**You get all errors at once.** Checks only depend on the IR and not on each other, so all of them run. If one reports
an error, no pass and no emitter runs. A warning is reported in the same way, but does not stop the run.

| Check | What it rejects |
|---|---|
| `CapabilityCheck` | A capability of the mapping profile that no pass implements, and a few others (`RIALTO-G002`) |
| `OptionsCheck` | Options of the build that do not fit the contract or that Fabrio cannot use (`RIALTO-G014`) |
| `WireNameCheck` | Names in an OpenAPI document that give no Kotlin name of their own (`RIALTO-G012`) |
| `MappingSupportCheck` | A kind of mapping that Fabrio does not generate yet (`RIALTO-G009`) |
| `UnionTypeCheck` | A union of value objects in a build without a domain (`RIALTO-G006`) |
| `DomainSupportCheck` | A part of a type that the generated classes would ignore (`RIALTO-G007`) |

**`CapabilityCheck` does not cover every profile.** It compares the capabilities of a profile with those of its passes,
but only for a feature that has this check. Today that is the mapping feature.

Of the other profiles it only rejects `lifecycle.reference-or-create`. Any other capability that Fabrio does not support
passes without an error.

## What does a pass do?

A pass works out one part of what must be generated, and writes no files. It reads the IR and the contributions of
earlier passes, and adds its own contributions. It also names the Rialto capabilities that it implements.

`Contributions` is a typed store. A pass writes a value under a `ContributionKey<T>` with `put`, which works once per
key. When several passes build one value together, they use `update`.

**A pass can rely on what came before.** It only runs on a contract that every check accepted. A pass can still report
an error itself with `ContributionWriter.report`, for a problem that only shows while it works. No later pass runs after
that.

| Pass | What it contributes |
|---|---|
| `DomainPass` | A Kotlin declaration for each type of the contract |
| `PropertyConstantsPass` | The property names of each OpenAPI schema |
| `MapperPass` | How each mapped schema maps to its domain class |

## What does an emitter do?

An emitter turns the IR and the contributions into files. It only formats. A decision that a pass could make belongs in
that pass.

Each `GeneratedFile` has a relative path and a text in UTF-8.

| Emitter | What it writes |
|---|---|
| `DomainEmitter` | `<domainPackage>.<Type>`, the class of a type |
| `PropertyConstantsEmitter` | `<modelPackage>.properties.<Schema><suffix>Properties`, with a constant for each property that a schema declares itself |
| `MapperEmitter` | `<modelPackage>.mapper.<Model>Mappers`, with the mapper functions of a schema |
| `MappingsEmitter` | `<Model>Mappings` and `<Model>CustomMapping`, next to the domain class, for the custom mappings of a schema |

## What does a run return?

A run returns a `PipelineResult`. It has the files sorted by path, and everything that the checks and passes reported. The contributions are only visible inside the module.

- **A rejected contract has no files.** This is so after an error of a check and after an error of a pass (C5.5).
- **A mistake of the user never throws.** A mistake in the contract, or an option that does not fit it, is a
  diagnostic. Only a bug in Fabrio or rialto-core throws, such as two emitters that write the same path.
- **The same contract always gives the same files.**

## Where do the domain classes come from?

A build either writes its domain classes itself or lets Fabrio generate them. The options decide which of the two it is.

| Mode | Options | Who writes the domain classes |
|---|---|---|
| Contract-first | `domainPackage` | Fabrio generates them from the contract |
| Code-first | `domainPackage` and `typeIndex` | You write them, and export the contract with `rialtoExport` |

**Contract-first.** A type `Parcel` is the class `<domainPackage>.Parcel`. A member `in-transit` of an enum is the
constant `InTransit`. See [Domain classes](internals/domain-classes.md).

**Code-first.** The export writes a type index next to the contract. The index says which class belongs to each type or
shape, and which constant, object or record belongs to each enum member. Fabrio reads it with the `TypeIndex` of
rialto-core, which is the same class that `rialto-export` writes it with.

Fabrio does not read your source code and does not guess a name. If a mapping needs a class or member that the index
lacks, the contract is rejected with `RIALTO-G006`. The same happens to a class without a package, because Kotlin cannot
import it.

**In both modes**, the commands of shapes belong in `domainPackage`. A class such as `ParcelMappings` comes in the
package of the domain class that it maps.

**Without `domainPackage`** there is no domain, so Fabrio generates no domain classes and no mappers.

**In the code:** `DomainNames` has a class for each mode, `Generated` and `Exported`.

## What are the options?

`FabrioOptions` holds what a build sets in its `fabrioGenerator` block.

| Option | What it is for |
|---|---|
| `apiPackage`, `modelPackage` | The packages of the wire code of an API source |
| `apiNameSuffix`, `modelNameSuffix` | What comes after the name of each API interface and wire model |
| `basePath` | The path under which the routes of an API source are served |
| `propertyNaming` | How a property of a schema gets its name in Kotlin: `camelCase` (the default), `snake_case` or `original` |
| `nameMappings` | The Kotlin names of single properties, such as `$type=kind,first-name=givenName` |
| `contractPackage` | The package of the code that comes from the contract itself |
| `columnsPackage` | The package of the column constants of the SQL sources |
| `domainPackage` | The package of the domain code that Fabrio generates |
| `typeIndex` | The type index of an exported domain |
| `sources` | The roots of the authored code, which no pass reads yet |

The first five rows are options of an API source. `apiPackage` holds for every source, and `shipment.apiPackage` only
for the source `shipment`. An option that a source does not set falls back to the one for every source.
[Which name does a property get?](internals/mapping.md#which-name-does-a-property-get) explains the two options for names.

`FabrioOptions.of` reads the options as the build writes them. It fails on an unknown key, so a typo is not ignored.

**Options are not part of the IR**, because they belong to Fabrio and not to the contract. `FabrioPipeline`
passes the options to each feature, and the feature gives each check, pass and emitter what it needs.

## How do I add a profile?

Each slice adds one or more profiles of Rialto. These are the steps:

1. Write a `Check` for each contract that the profile cannot generate. Use the `RIALTO-G…` error of the reference.
2. Write the passes. Each pass declares its capabilities and contributes under its own keys.
3. Write the emitters for the files that belong to the profile.
4. Put them together in a `Feature`, each with the options that it needs, and add that feature to `FabrioPipeline.kt`.
5. Add a `CapabilityCheck` to the feature once Fabrio generates all of the profile, apart from what the check rejects.
6. Run `ReferenceOutputTest` and fix every file that differs from the [reference output](internals/testing.md).
7. Raise the numbers in `coverage.properties`. Mark each case that the profile now rejects as `rejected`.

This example is a complete profile with one pass and one emitter. It writes an empty class for each entity:

```kotlin
internal val ENTITY_CLASSES = ContributionKey.of<Map<String, String>>("domain.entity-classes")

internal object EntityClassPass : Pass {
    override val name = "domain.entity-classes"
    override val capabilities = setOf("domain.entity")

    override fun contribute(ir: ContractIr, contributions: ContributionWriter) {
        val entities = ir.types.values.filterIsInstance<TypeIr.Entity>()
        contributions.put(ENTITY_CLASSES, entities.associate { it.name to "${it.name}Entity" })
    }
}

internal class EntityClassEmitter(private val contractPackage: String) : Emitter {
    override val name = "domain.entity-classes"

    override fun emit(ir: ContractIr, contributions: Contributions) =
        contributions.getValue(ENTITY_CLASSES).map { (type, name) ->
            val directory = contractPackage.replace('.', '/')
            GeneratedFile("$directory/$name.kt", "package $contractPackage\n\nclass $name // $type\n")
        }
}

internal fun entityClassFeature(options: FabrioOptions) =
    Feature(
        checks = emptyList(),
        passes = listOf(EntityClassPass),
        emitters = listOf(EntityClassEmitter(requireNotNull(options.contractPackage))),
    )
```
