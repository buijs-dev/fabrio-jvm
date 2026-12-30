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
package dev.buijs.fabrio.codegen.pipeline

/**
 * Holds everything that Fabrio needs to generate one profile of Rialto, such as the mapping profile.
 *
 * The package of a profile has one function that creates its feature from the options, such as `mappingFeature`.
 *
 * The [Pipeline] does not run one feature after the other. It first runs the checks of every feature, then all passes,
 * and then all emitters. The author of a contract therefore sees the errors of all checks at once.
 */
internal class Feature(
    val checks: List<Check>,
    val passes: List<Pass>,
    val emitters: List<Emitter>,
)
