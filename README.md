# Fabrio JVM

[![](https://img.shields.io/badge/Buijs-Software-blue)](https://buijs.dev/)
[![GitHub](https://img.shields.io/github/license/buijs-dev/fabrio-jvm?color=black)](https://github.com/buijs-dev/fabrio-jvm/blob/main/LICENSE)
[![codecov](https://codecov.io/gh/buijs-dev/fabrio-jvm/branch/develop/graph/badge.svg)](https://codecov.io/gh/buijs-dev/fabrio-jvm)
[![CodeScene Average Code Health](https://codescene.io/projects/89502/status-badges/average-code-health)](https://codescene.io/projects/89502)
[![CodeScene System Mastery](https://codescene.io/projects/89502/status-badges/system-mastery)](https://codescene.io/projects/89502)

Fabrio is the opinionated framework on [Rialto](https://github.com/buijs-dev/rialto-spec): libraries
and code generation for Kotlin services on Quarkus and PostgreSQL. Fabrio JVM is its reference
server generator and runtime: it reads a Rialto contract and generates the persistence, search,
commands, REST resources and mappers around it.

The documentation is the site [fabrio.buijs.dev](https://fabrio.buijs.dev), built from
[`site/`](site).

## Status

Fabrio JVM is built in slices on the way to 1.0.0. The generator reads the contract into an IR,
a pass per profile adds its meaning, and emitters write the files; see
[docs/architecture.md](docs/architecture.md). The errors that Fabrio can give are in
[docs/diagnostics.md](docs/diagnostics.md). Every file the pipeline produces for the example
applications and the test contracts of rialto-spec is byte for byte equal to the reference output;
each slice reproduces more of it, one profile at a time. The 15 test contracts that the reference
rejects are the exception: the files of one are not compared until Fabrio rejects it too.

| # | Slice | fabrio-jvm | Status |
|---|---|---|---|
| 0 | Foundation | the build, `ContractIr`, passes, contributions, emitters, the pipeline and the safety net | done |
| 1 | Domain and mapping | types, value objects, unions, mappers | in review |
| 2 | REST and errors | wire models, resources, problem details, generating from Gradle | planned |
| 3 | Persistence | statements, row mapping, migration checks | planned |
| 4 | Query | filter, sort, pagination, count | planned |
| 5 | Lifecycle | create, update, delete, transitions, idempotency | planned |
| 6 | Auth | principals, policies, API keys, `via` | planned |
| 7 | Events | outbox, transport, SSE | planned |
| 8 | Presentation | none (a client concern) | planned |
| 9 | Versions and compatibility | several API versions | planned |
| 10 | Ecosystem | the generator protocol, claims | planned |

The Gradle plugin `dev.buijs.fabrio` comes with slice 2. The other runtime modules (`fabrio-http`, the persistence,
Quarkus and event modules) come with the slice that needs them.

## Modules

| Module | Contents |
|---|---|
| `fabrio-codegen` | The generator: `ContractIr` from a Rialto contract, the passes per profile and the emitters |
| `fabrio-foundation` | What generated code needs at runtime and that belongs to no framework: the validation of the constraints in the domain classes |
| `fabrio-bom` | Module versions as a platform |

Snapshots are on Repsy: `https://repo.repsy.io/mvn/buijs-dev/maven`.

## Building

```shell
./gradlew build kotlinStyleCheck   # build does not run the style check
```

The build uses the convention plugins and the version catalog of
[gradle-conventions](https://github.com/buijs-dev/gradle-conventions) (`dev.buijs.conventions.*`). Only what is specific
to Fabrio is here: the plugin `fabrio-api` in [`build-logic/`](build-logic) and the versions in
[`local.versions.toml`](local.versions.toml). The conventions and `rialto-core` (the contract model), which
`fabrio-codegen` depends on, resolve from Maven Local or Repsy.

The test `ReferenceOutputTest` prints how much of the reference output the pipeline produces, and
writes it to `fabrio-codegen/build/reports/reference/coverage.txt`.

The site:

```shell
cd site
npm ci
npm run dev      # or: npm run build (checks every link) and npm run preview
```

## Workflows

The workflows in [`.github/workflows`](.github/workflows) call
[ci-templates](https://github.com/buijs-dev/ci-templates) where one fits:

| Workflow | When | What |
|---|---|---|
| `ci.yml` | pull requests, pushes to `main` and `develop` | `assemble`, `check` and `kotlinStyleCheck`, the site build and the coverage; on `develop`, when all of that passed, the `-SNAPSHOT` version to Repsy |
| `pages.yml` | push to `develop` | the site to GitHub Pages |
