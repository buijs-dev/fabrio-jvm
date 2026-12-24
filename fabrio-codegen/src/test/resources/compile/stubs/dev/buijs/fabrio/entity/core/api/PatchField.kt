// A stub of the entity runtime of Fabrio, for the compile test: a field of a partial update.
package dev.buijs.fabrio.entity.core.api

sealed interface PatchField<out T> {
    data class Value<T>(
        val value: T?,
    ) : PatchField<T>

    data object Unset : PatchField<Nothing>
}
