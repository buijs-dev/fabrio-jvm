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
package dev.buijs.fabrio.codegen.ir

/**
 * Returns [start] and everything that [next] leads to from there, directly or through others.
 *
 * Each element comes once, in the order in which it is found. A cycle is therefore no problem.
 */
internal fun <T> closure(
    start: Collection<T>,
    next: (T) -> Collection<T>,
): Set<T> {
    val found = LinkedHashSet(start)
    val open = ArrayDeque(found)
    while (open.isNotEmpty()) {
        open += next(open.removeFirst()).filter(found::add)
    }

    return found
}
