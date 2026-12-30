// A stub of the entity runtime of Fabrio, for the compile test: a conversion an application provides.
package dev.buijs.fabrio.entity.core.spi

interface TypeConverter<S, T> {
    fun convert(raw: S?): T?
}
