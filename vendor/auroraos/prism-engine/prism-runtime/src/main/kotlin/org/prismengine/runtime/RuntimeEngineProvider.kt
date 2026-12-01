// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import java.io.File
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.PRISM_ENGINE_ABI_VERSION
import org.prismengine.core.PrismEngineProvider
import org.prismengine.core.ResolvedArchetype

/**
 * Default [PrismEngineProvider] backed by `:prism-runtime`.
 *
 * Packaged inside AOSP shared library `org.prismengine.engine` so updating that single
 * system shared runtime upgrades every Prism-enabled app without recompiling host APKs.
 */
class RuntimeEngineProvider : PrismEngineProvider {
    override val abiVersion: Int = PRISM_ENGINE_ABI_VERSION
    override val engineVersion: Int = ENGINE_VERSION
    override val engineName: String = "PrismEngine Runtime"

    override fun loadArchetype(packFile: File, packageName: String?): ResolvedArchetype {
        if (!packFile.isFile) {
            return ResolvedArchetype(archetype = BaselineMd3eArchetype)
        }
        return runCatching {
            val pack = PackIo.read(packFile)
            ResolvedArchetype(
                archetype = ProgrammableArchetype(pack, packageName),
                packId = pack.manifest.id,
            )
        }.getOrElse { failure ->
            ResolvedArchetype(
                archetype = BaselineMd3eArchetype,
                diagnostic = failure.message ?: failure.javaClass.simpleName,
            )
        }
    }
}
