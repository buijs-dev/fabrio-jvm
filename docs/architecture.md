# Architecture

Fabrio JVM generates a Kotlin service from a Rialto contract in four steps:

```text
contract ──frontend──▶ ContractIr ──checks──▶ ──passes──▶ contributions ──emitters──▶ files
```

Everything lives in `fabrio-codegen`, in the packages `dev.buijs.fabrio.codegen.frontend` (contract to IR),
`.ir` (the IR) and `.pipeline` (passes, contributions, emitters and the run).

## The IR

`ContractFrontend.load(file)` validates the contract with rialto-core, loads its sources, and
builds a `ContractIr` (package `ir`). An invalid contract is a `ContractLoadException` with the
errors of rialto-core's validation; the warnings of a valid one stay with the IR (`ContractIr.warnings`).
Remote sources are read offline, from the cache that `rialto validate` fills: a build that
generates neither reaches the network nor writes the lock.

The IR is the contract, typed, with its references resolved:

- every section of contract format 1.0.0: sources, types, shapes, operations, mappings, storage,
  events, streams, subscriptions, views, navigation, errors and auth;
- each element keeps its rialto-core `declaration`, and adds what it refers to: the kind of each
  named type (`TypeRef.Named`), the OpenAPI operation of an operation (`RestBinding`), the SQL
  table of a storage (`TableRef`), the AsyncAPI channel of an event, of a stream and of the dead
  letters of a subscription, and the security scheme of a scope or API key (`DocumentRef`);
- a projection has the properties its paths end in, and a shape property the property of its source
  it narrows;
- other names in the contract, such as the events of a stream or the operations of a view, stay
  names: `ContractIr.event`, `operation`, `view` and the other lookups give their IR;
- maps keep the order of the contract.

The IR is not Fabrio-specific: what Fabrio decides is a contribution. Passes never change it; the
rialto-core model and the source documents it holds are mutable, so that is a convention. It reads
no source text: what the generator knows, the contract says. It keeps the contract document, so
`ContractIr.locate(pointer)` gives the file, also of a fragment, and the line of every element.

The frontend checks nothing again (K1.7): validation already resolved every reference, and
`ContractResolver` looks them up through rialto-core (`Sources.element`, `Sources.table`,
`ExternalRef`, `RestOperation`), so both read a reference the same way. A lookup that still fails
is a gap in rialto-core, an `IllegalStateException`, not a finding for the author. The sources are
looked up by `ContractResolver` itself; every other section is built by an extension of it in the
frontend file named after the file of its IR (`TypeIrs.kt` for `TypeIr.kt`, `AuthIrs.kt` for
`AuthIr.kt`).

The packages `ir` and `frontend` depend on rialto-core alone, not on `pipeline` or the options: a
second generator on the JVM would need the same IR. They stay in `fabrio-codegen` while the IR
still changes with the slices, and move to Rialto when a second JVM generator starts or the IR is
stable after slice 3; the checks, passes, emitters and options stay Fabrio's. A generator outside
the JVM needs the IR in a language-neutral form, which is the generator protocol of slice 10.

## Checks

A `Check` is one rule of what Fabrio can generate. It reads only the IR and reports, through its
`Reporter`, `Severity.ERROR` with a stable identifier of Fabrio's own (`RIALTO-G…`) and the JSON
Pointer of the element: not an exception, which is a failure of Fabrio itself (C5.11). The store
turns each report into a `GenerationDiagnostic` with the check and the location of the element,
in the fragment that declares it. Checks depend on nothing but the IR, so every check runs: a
rejected contract comes back with all its errors at once, as the reference expects (`contract-binary`
has two). When a check reported an error, no pass and no emitter runs. A warning is reported the
same way and does not stop the run.

## Passes and contributions

A `Pass` implements one part of a profile. It names the Rialto capabilities it implements, reads
the IR and what earlier passes contributed, and writes contributions. `Contributions` is a typed
store: a `ContributionKey<T>` is `put` once, and `update` lets several passes add to one value.

A pass runs on a contract no check rejected: what Fabrio cannot generate is a check's to reject.
A pass reports through `ContributionWriter.report` the same way. An error it still reports stops
the run: no later pass runs, so a pass can rely on what the passes before it contributed.

## Emitters

An `Emitter` turns the IR and the contributions into `GeneratedFile`s: a relative path and UTF-8
text. Emitters decide nothing a pass could decide; they format.

`Pipeline(checks, passes, emitters).run(contract)` runs every check, then the passes in order,
then the emitters, and returns a `PipelineResult`: the files sorted by path, the contributions,
the warnings of validation and what the checks and passes reported. An error of a check still
lets the other checks run, but no pass and no emitter; an error of a pass stops the passes after
it and the emitters. Either way the contract is rejected and the result has no files
(`rejected`, C5.5). Two emitters writing one path is an error. The same contract always gives the same files.
`Pipeline.fabrio(options)` is Fabrio's own pipeline; slice 0 has no checks, passes or emitters yet.

## Options

`FabrioOptions` holds what the build sets in its `fabrioGenerator` block: per OpenAPI source the
packages, name suffixes and base path of its wire code (`ApiOptions`; `<source>.apiPackage`
falls back to `apiPackage`), the `contractPackage`, the `columnsPackage` and the roots of the
authored code. `FabrioOptions.of` reads them from the keys as written and fails on an unknown one.
The options are Fabrio's, not the contract's, so the IR never holds them: `Pipeline.fabrio(options)`
constructs each pass and emitter with the options it needs, and the `Pass` and `Emitter`
interfaces stay the same.

## The safety net

The reference outputs under `fabrio-codegen/src/test/resources/reference` are the target output:
the files that the passes and emitters must reproduce byte for byte, per case.

| Path | Holds |
|---|---|
| `cases/<case>.properties` | the `contract` of the case, and the generator options of the case |
| `inputs/` | the 3 example applications and the 32 valid test contracts of rialto-spec, with their sources |
| `expected/<case>/output/` | the target files of the case (822 in all) |
| `expected/<case>/outcome.txt` | whether the case has output, or the errors that the contract gives |
| `coverage.properties` | per case, how many reference files the pipeline must produce at least, or `rejected` |

`ReferenceOutputTest` runs `Pipeline.fabrio` with the options of the case on every case. A file the pipeline produces must be in
the reference and equal to it byte for byte; a file the reference does not have fails too. The
test reports the coverage, the reference files produced so far, in
`build/reports/reference/coverage.txt`; slice 0 produces 0 of 822. `coverage.properties` is the
ratchet: per case, how many files the pipeline already reproduces. Later slices raise it, one
profile at a time; it never goes down.

A case whose `outcome.txt` is `failed` lists the errors it is rejected with, one `<id> <message>`
per line. Once the pipeline rejects such a case, its errors must be exactly those; the pipeline
may never reject a case that the reference generates. The slice that makes the rejection marks
the case `rejected` in `coverage.properties`: from then on it must stay rejected, so a rejection
cannot silently disappear. The report counts the rejected cases too.

The reference output is frozen: it was generated once with the previous generator, which is
retired, and is not regenerated. A change to the target output is made by hand. The inputs are
0.7 MB and the expected files 1.8 MB, about 340 KB compressed.

## How a slice adds a profile

1. Write a `Check` for each contract the profile cannot generate, with the `RIALTO-G…` error of
   the reference.
2. Write the passes of the profile: each implements `Pass`, declares its capabilities and
   contributes under its own keys.
3. Write the emitters of the files that the profile owns, from the IR and the contributions.
4. Add them to `Pipeline.fabrio`, each constructed with the options it needs.
5. Run `ReferenceOutputTest`, fix every file that differs, and raise `coverage.properties` to the
   new numbers; mark each case the profile now rejects `rejected`.

```kotlin
val ENTITY_CLASSES = ContributionKey.of<Map<String, String>>("domain.entity-classes")

object EntityClassPass : Pass {
    override val name = "domain.entity-classes"
    override val capabilities = setOf("domain.entity")

    override fun contribute(ir: ContractIr, contributions: ContributionWriter) {
        contributions.put(ENTITY_CLASSES, ir.typesOf<TypeIr.Entity>().associate { it.name to "${it.name}Entity" })
    }
}

class EntityClassEmitter(private val contractPackage: String) : Emitter {
    override val name = "domain.entity-classes"

    override fun emit(ir: ContractIr, contributions: Contributions) =
        contributions.getValue(ENTITY_CLASSES).map { (type, name) ->
            val directory = contractPackage.replace('.', '/')
            GeneratedFile("$directory/$name.kt", "package $contractPackage\n\nclass $name // $type\n")
        }
}

fun fabrio(options: FabrioOptions) =
    Pipeline(
        passes = listOf(EntityClassPass),
        emitters = listOf(EntityClassEmitter(requireNotNull(options.contractPackage))),
    )
```
