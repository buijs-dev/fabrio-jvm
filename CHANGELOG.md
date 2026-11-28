# Changelog

## [Unreleased]

### Slice 0: foundation

- `fabrio-bom`: aligns the versions of all published Fabrio modules.
- `fabrio-codegen`: the new code generator, built around an intermediate representation.
  - `ContractFrontend.load` reads a contract (format 1.0.0, also over several files) into a `ContractIr`
    with every reference resolved. An invalid contract throws a `ContractLoadException` with its
    diagnostics.
  - `Pipeline` runs a contract through passes and emitters and returns a `PipelineResult` with the
    generated files. A pass can reject a contract with a `GenerationDiagnostic`; a rejected run produces
    no files.
  - Extension points: `Pass`, `Emitter` and `Contributions` (typed, keyed by `ContributionKey`).
  - `Pipeline.fabrio` has no passes or emitters yet, so it generates nothing.
