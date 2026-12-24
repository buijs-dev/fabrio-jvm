/**
 * Copyright (c) 2021 - 2026 Buijs Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 */
package dev.buijs.fabrio.codegen.api

import dev.buijs.rialto.core.diagnostics.api.Location
import dev.buijs.rialto.core.diagnostics.api.Severity

/**
 * A finding of the generation, with an identifier of Fabrio itself (C5.11).
 *
 * These identifiers are separate from the standard codes of validation. After a finding with [Severity.ERROR] the run
 * generates no files (C5.5).
 */
public data class GenerationDiagnostic(
    public val severity: Severity,
    /** The stable identifier, such as `RIALTO-G006`. */
    public val id: String,
    public val message: String,
    /**
     * The place in the contract that the finding is about, or `null` when it is about the options of the build.
     *
     * It has the file, also when that is a fragment, the line and column, and the JSON Pointer.
     */
    public val location: Location?,
    /** The check or pass that reported it. */
    public val reporter: String,
) {
    override fun toString(): String {
        val place = location?.let { " ($it)" }.orEmpty()
        return "$id $message$place"
    }
}

/** Returns whether one of these findings is an error, which rejects the contract. */
internal fun Iterable<GenerationDiagnostic>.hasErrors(): Boolean = any { it.severity == Severity.ERROR }
