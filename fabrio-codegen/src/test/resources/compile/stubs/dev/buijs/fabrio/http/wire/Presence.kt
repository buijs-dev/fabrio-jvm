// A stub of the wire runtime of Fabrio, for the compile test: a property that can be absent, null or a value.
package dev.buijs.fabrio.http.wire

class Presence<T> private constructor(
    val isPresent: Boolean,
    private val value: T?,
) {
    @Suppress("UNCHECKED_CAST")
    fun get(): T = if (isPresent) value as T else throw NoSuchElementException()

    fun orElse(other: T): T = if (isPresent) get() else other

    companion object {
        fun <T> of(value: T): Presence<T> = Presence(true, value)

        fun <T> absent(): Presence<T> = Presence(false, null)
    }

    /** An optional property that does not take null: null is absent. */
    object NonNull {
        fun <T : Any> of(value: T?): Presence<T?> = if (value == null) absent() else Presence.of(value)
    }
}
