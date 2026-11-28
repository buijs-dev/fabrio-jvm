# Changelog

## [Unreleased]

### Slice 0: foundation

- `fabrio-bom`: aligns the versions of all published Fabrio modules.
- `fabrio-codegen`: the new code generator, built around an intermediate representation.
  - `ContractFrontend.load` reads a contract (format 1.0.0, also over several files) into a `ContractIr`
    with every reference resolved. An invalid contract throws a `ContractLoadException` with its
    diagnostics.
  - `Pipeline` runs a contract through passes and emitters and returns a `PipelineResult` with the
    generated files. A pass can reject a contract with an error; it comes back as a `GenerationDiagnostic`
    with the pass and the file and line of the contract element, also in a fragment. A rejected run runs
    no later pass and produces no files.
  - Extension points: `Pass`, `Emitter` and `Contributions` (typed, keyed by `ContributionKey`).
  - `FabrioOptions` reads the generator options (packages, name suffixes and base path per API source,
    `contractPackage`, `columnsPackage`, authored sources); `Pipeline.fabrio(options)` builds Fabrio's
    pipeline with them. It has no passes or emitters yet, so it generates nothing.
