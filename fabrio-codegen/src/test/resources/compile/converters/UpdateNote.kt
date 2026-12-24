// The command of the shape `PatchNote`, as Fabrio represents a merge patch (docs/internals/mapping.md).
// Fabrio does not generate commands yet: the compile test compiles the mappers against this one.
package q

import dev.buijs.fabrio.entity.core.api.PatchField
import java.time.Instant

data class UpdateNote(
    val at: PatchField<Instant> = PatchField.Unset,
    val seen: PatchField<Instant?> = PatchField.Unset,
)
