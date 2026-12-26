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

package dev.buijs.fabrio.gradle

import dev.buijs.kotlinstyle.gradle.KotlinStyleExtension
import org.gradle.api.Project

/** The license header of `.kt` sources (Apache-2.0, Buijs Software). */
const val LICENSE_HEADER: String = """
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
"""

/**
 * The Kotlin style plugin (dev.buijs.kotlin-style) with the license header of [LICENSE_HEADER]. A build formats the
 * sources, but not in CI: there the style check must see them as they were committed.
 */
fun Project.configureFormatting() {
    extensions.configure(KotlinStyleExtension::class.java) {
        licenseHeader.set(LICENSE_HEADER.trim())
        applyOnBuild.set(!providers.environmentVariable("CI").isPresent)
    }
}
