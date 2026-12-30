---
title: "Getting started"
description: "A Fabrio service from a Rialto contract"
---

A Fabrio service starts from a Rialto contract: the types, the operations, the mappings, the
storage and the sources (OpenAPI, AsyncAPI, SQL migrations) the contract refers to. Fabrio is a
[Rialto generator](https://rialto.buijs.dev/): it generates what lies between the HTTP request and
the database, and you write the rules and the service.

This page grows with the slices. Domain and mapping (slice 1) is the first profile that
`fabrio-codegen` generates code for; the build setup comes with the Gradle plugin. Until then,
Fabrio JVM has no published generator or plugin.

## Repositories and versions

Every Fabrio module has the same version. Import the BOM and leave the versions of the modules
out. Snapshots (`-SNAPSHOT`) are on Repsy:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://repo.repsy.io/mvn/buijs-dev/maven") // snapshots only
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("dev.buijs.fabrio:fabrio-bom:1.0.0-SNAPSHOT"))
    implementation("dev.buijs.fabrio:fabrio-foundation")
}
```

## The domain: from the contract or from your code

Fabrio works with the domain in one of two ways, chosen by the options:

- **Contract-first** (`domainPackage`): Fabrio generates the domain classes from the contract, a `data class` per
  entity and value object, an `enum class` or sealed interface per enum, and a sealed interface per union. Each
  class checks the constraints of the contract when it is constructed and throws a `ValidationException` for a
  value that breaks them, so no invalid value is made. The class keeps the list, set, map or `ByteArray` you give it:
  do not change it afterwards.
- **Code-first** (`domainPackage` and `typeIndex`): you write the domain with rialto-annotations and export the
  contract with `rialtoExport`. Fabrio generates no domain classes; it takes their names from the type index that the
  export writes next to the contract.

A rule that the contract cannot express is an invariant: `invariant: validCurrency` on `Amount` makes the generated
class call `AmountInvariants.validCurrency(this)`, a function you write in the domain package:

```kotlin
object AmountInvariants {
    fun validCurrency(amount: Amount) {
        if (amount.currency == "EUR" && amount.value.scale() > 2) {
            throw ValidationException(FieldError("value", FieldError.INVARIANT))
        }
    }
}
```

Without it, the service does not compile.
