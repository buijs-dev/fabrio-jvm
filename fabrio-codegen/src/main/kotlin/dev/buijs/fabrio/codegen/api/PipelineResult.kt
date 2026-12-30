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

import dev.buijs.fabrio.codegen.pipeline.Contributions

/**
 * The result of one run.
 *
 * It has the files sorted by path and every finding of the checks and passes. A rejected run has no files (C5.5).
 */
public class PipelineResult internal constructor(
    public val files: List<GeneratedFile>,
    /** What the passes contributed, for the tests of a pass. */
    internal val contributions: Contributions,
    /** The findings of the checks and then of the passes, in the order in which they were reported. */
    public val diagnostics: List<GenerationDiagnostic>,
) {
    /** Whether a check or a pass rejected the contract or the options of the build. */
    public val rejected: Boolean
        get() = diagnostics.hasErrors()

    init {
        require(!rejected || files.isEmpty()) { "A rejected run has no files" }
    }
}
