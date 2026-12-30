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
package dev.buijs.fabrio.codegen.domain

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.Feature

/** Returns the feature that generates the domain classes of the contract. */
internal fun domainFeature(options: FabrioOptions): Feature =
    Feature(
        checks = listOf(UnionTypeCheck(options), DomainSupportCheck(options)),
        passes = listOf(DomainPass(options)),
        emitters = listOf(DomainEmitter),
    )
