# Reference output

These are the files that Fabrio must generate byte for byte. [Testing](../../../../../docs/internals/testing.md)
explains how the tests use them.

The previous generator made these files once. It no longer exists, so every change since then was made by hand. This
page lists those changes, so that you can see why a file differs from what that generator wrote.

## Changes in slice 1

### Inputs

Slice 1 of Rialto got new rules, and the inputs follow them. None of these changes gives a contract another meaning.

- In mappings, `from` is now called `source`.
- The `members` of enums and the `variants` of unions are written in full, because equal names no longer correspond.
- A mapping names each property of both sides, under `properties` or in `ignore` (M2.11). In `mapping-paths` a match has a
  `loadoutId`, so that the path keys cover the whole loadout (M2.10).
- Create shapes cover all required properties.
- `role: actor` no longer has an `as`, and mappings no longer have `nullAs`.
- An `integer` has `format: int32` wherever the output has an `Int`, as in rialto-spec. The previous generator gave an
  `Int` with or without that format, so the output is unchanged.

**The example applications** also set `domainPackage` and `typeIndex`. The previous generator did not need them, because
it found the domain classes in the authored source.

**The type index** `contract.jvm.json` of the example applications was not exported. Their code still has annotations
that rialto-annotations does not have, so it cannot be exported again. The file was derived from the authored classes,
in the form that `rialtoExport` writes.

### Expected files

| Files | What changed | Why |
|---|---|---|
| The mappers of `PatchShipmentContents` | A null for `lines` or `packages` fails | A null may not disappear silently (M3.2, M3.4) |
| The mappers and wire models of `Shipment` and `PatchShipmentContents` | `serviceCodes` and the `lines` of the patch may not be null | The OpenAPI documents no longer allow null there, as in rialto-spec (M3.12, `RIALTO-P051`) |
| All files of `contract-domain` | New | The previous generator rejected this case. The files were written and checked by hand, and compile |
| `Colour` in `contract-domain` | Has the function `other` | The mappers need it for unknown values |
| `ThingCurrency` in `contract-domain` | Checks the constraints of its source | A mapper can also make a projection |
| `Amount`, `Thing` and `ThingCurrency` in `contract-domain` | Hold their constraints as constants in the companion object | A class makes each constraint once, and not for every object |
| `Amount`, `Thing` and `ThingCurrency` in `contract-domain` | Name a constraint with the class around it, such as `Constraint.MaxLength` | The constraints are nested in the sealed class they belong to |
| `Amount`, `Thing` and `ThingCurrency` in `contract-domain` | Name the constraints in `dev.buijs.fabrio.validation.api` | The public API of a module is in an `api` package |
| The mappers of the unions `Recipient` and `HandlingUnit` | Are `internal` | All other mappers are too |
| The mappers and `Mappings` of `Shipment`, `TrackingScan` and `Carrier` | Convert their scalars and enums themselves | The previous generator used an injected `TypeConverter`, against M3.1 and M3.5 |
| `ReplaceCarrierV<n>Mappings` and `ShipmentsV2Resource` | Use `ValidationException` and `FieldError` of `dev.buijs.fabrio.validation.api`, with the property name instead of a JSON pointer | The runtime has these classes only there |
| The mappers of the example applications with a `<Model>Mapping` interface | Have an empty line after that interface | It separates the interface from the first function |
| The `<Model>CustomMapping` interfaces | Have one empty line after the package instead of two | The second line had no purpose |
| `CarrierV2Mappings` and `TrackingScanV<n>Mappings` | Removed | Nothing needs them any more. The number of files went from 833 to 827 |

The status converters in the authored code of the example applications were removed too, because the mappers now convert
the status themselves. `Invariants` and `ShipmentIntake` use the `FieldError` of `dev.buijs.fabrio.validation.api`.
