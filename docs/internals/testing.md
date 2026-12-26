# Testing

Fabrio writes code, so a normal unit test is not enough. We want to know that the generated code is what we expect, that
it compiles, and that it does the right thing when it runs. This page explains the tests that check this, for a
developer who changes the generator.

| Question | Test |
|---|---|
| Are the generated files exactly right? | [`ReferenceOutputTest`](#how-do-we-check-the-generated-files) |
| Does the generated code compile? | [`GeneratedCodeCompilesTest`](#how-do-we-check-that-the-code-compiles) |
| Does it do the right thing? | [The tests in the package `compile`](#how-do-we-check-what-the-code-does) |
| Did we test all of the generator? | [Kover](#what-does-the-coverage-tell-us) |

## How do we check the generated files?

The *reference output* is a set of files that Fabrio must generate exactly. `ReferenceOutputTest` generates each case
and compares the files byte for byte. The reference is in `fabrio-codegen/src/test/resources/reference`:

| Path | What is in it |
|---|---|
| `cases/<case>.properties` | The contract of the case and the options of the generator |
| `inputs/` | The three example applications and the 32 valid test contracts of rialto-spec, with their sources |
| `expected/<case>/output/` | The files that Fabrio must generate |
| `expected/<case>/outcome.txt` | Whether the case has files, or the errors that it must give |
| `coverage.properties` | How many files Fabrio must already generate for each case |

The test fails if a generated file differs from the reference, and also if the reference does not have that file. A
reference file that Fabrio does not generate yet is no failure. It only counts as missing.

### How do we keep track of progress?

`coverage.properties` has the smallest number of files that each case must give. Each slice generates more files and
raises the numbers. The test fails if a case gives fewer files than its number.

The test counts the files of a case and does not remember which ones they were. If one file disappears while a new one
appears in the same case, the number stays the same and the test does not notice.

The test writes the current state to `fabrio-codegen/build/reports/reference/coverage.txt`. After slice 1, Fabrio
generates 295 of the 827 files.

### What about contracts that must be rejected?

Some cases have `failed` in `outcome.txt`, followed by the errors that they must give. Each error is on a line of its
own, as `<id> <message>`.

- **Fabrio rejects the case.** The errors must then be exactly those of the reference.
- **Fabrio does not reject the case yet**, because the check does not exist. The test does not compare its files,
  because the reference has none.
- **Fabrio rejects a case that should work.** This always fails the test.

The slice that adds the check marks the case as `rejected` in `coverage.properties`. From then on it must stay rejected.

### Can I change the reference?

Only by hand, and only when the output that we want really changes. The reference was generated once with the previous
generator, which no longer exists, so nothing can generate it again.

The inputs do follow the specification. If rialto-core starts to reject an input, change that input to the new rules
without changing what it means. The expected files then still hold.

Copy a test contract from rialto-spec if it has a new version there. Otherwise change it by hand.

The [README of the reference](../../fabrio-codegen/src/test/resources/reference/README.md) lists every change that we
made by hand, and why.

**In the code:** `Reference` reads the cases and compares the files.

## How do we check that the code compiles?

`GeneratedCodeCompilesTest` compiles the generated files of `contract-domain`, `example-shipment` and
`example-shipment-rabbitmq` with the real Kotlin compiler. A file can be equal to the reference and still not fit the
code around it. This test finds that.

Fabrio does not generate a whole application yet. The test therefore adds what is missing:

- **Files from the reference** that the generated files use, such as the wire models and `PatchFieldSupport.kt`. The
  test finds them by following the names in the code.
- **The authored code** of the example application. The test leaves out the annotations of the previous generator,
  because rialto-annotations does not have them. The generated code does not need them.
- **Libraries**, which are `fabrio-foundation`, the jakarta APIs and the annotations of Jackson.
- **Stubs** of runtime modules that come in a later slice, such as `Converters`, `PatchField` and `Presence`. They are
  in `src/test/resources/compile/stubs`.

A stub only declares what the generated code calls. The slice that brings the real module replaces the stub. The
converters in the stub `Converters` do work, because other tests run them.

**Small contracts.** The test also compiles contracts that each cover one subject. They are in
`src/test/resources/compile`:

| Contract | What it covers |
|---|---|
| `conversions` | Every pair of types that correspond (M3.13), in both directions |
| `converters` | A converter for each null and scope setting (M3.9) |
| `members` | The `members` of an enum in a list, a set and a map |
| `maps` | Maps with each kind of key |
| `unions` | A union with a custom mapping and a variant without properties |
| `unique` | The keys of `uniqueItems` |
| `names` | Names that are keywords, and texts with quotes or line breaks |
| `nullable-ref` | A reference that may be null in OpenAPI 3.0 |

Fabrio does not generate wire models yet. The wire models of these contracts, such as `Reading.kt`, are therefore
written by hand.

## How do we check what the code does?

The tests in the package `compile` generate a small contract, compile it, and run the result. A test gives a few
expressions and checks their outcome. It does not matter how the mapper is written, only what it does:

```kotlin
val outcomes =
    outcomes(
        schemas,
        contract,
        listOf("api.model.Parcel(status = \"done\").toParcel()"),
    )

assertThat(outcomes).containsExactly("Parcel(status=Delivered)")
```

Use this kind of test for a bug in the generated code. Write the test first and see it fail.

**In the code:** a test extends `CompileFixture`. `WireModelSource` writes the wire models for it.

## What does the coverage tell us?

Kover fails the build if the tests do not reach every line and every branch of `fabrio-codegen`. It runs as
`koverVerify`, which is a part of `check`.

This is strict for a reason. A line that no test reaches writes code that nobody has seen compile.

**Do not keep a branch for a contract that Rialto rejects.** No test can reach it. Rely on the validation instead, and
say so in a comment.
