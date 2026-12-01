// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import java.io.File
import java.util.ServiceLoader

/**
 * Stable binary contract version between thin static [prism-core] hosts and
 * an independently updatable system-wide PrismEngine shared runtime.
 */
const val PRISM_ENGINE_ABI_VERSION = 1

/**
 * Result of resolving an external `.prism` pack through the active [PrismEngineProvider].
 */
data class ResolvedArchetype(
    val archetype: PrismArchetype = BaselineMd3eArchetype,
    val packId: String? = null,
    val diagnostic: String? = null,
)

/**
 * Service Provider Interface implemented by the updatable shared PrismEngine runtime
 * (e.g. AOSP `<uses-library android:name="org.prismengine.engine" />`).
 *
 * Host apps link only against [prism-core] and delegate theme loading through this SPI so
 * upgrading the single system-wide engine updates every Prism-enabled app automatically.
 */
interface PrismEngineProvider {
    val abiVersion: Int
    val engineVersion: Int
    val engineName: String

    fun loadArchetype(packFile: File, packageName: String? = null): ResolvedArchetype
}

/**
 * Discovers the highest-version ABI-compatible [PrismEngineProvider] from the active classloader
 * (such as an AOSP shared library injected via `<uses-library>`), with automatic fallback to
 * [BaselineMd3eArchetype] if no compatible shared engine is present or if loading throws.
 */
object PrismEngineLoader {
    fun discover(
        classLoader: ClassLoader = PrismEngineProvider::class.java.classLoader ?: ClassLoader.getSystemClassLoader(),
        expectedAbi: Int = PRISM_ENGINE_ABI_VERSION,
    ): PrismEngineProvider? {
        return runCatching {
            ServiceLoader.load(PrismEngineProvider::class.java, classLoader)
                .asSequence()
                .filter { runCatching { it.abiVersion == expectedAbi }.getOrDefault(false) }
                .maxByOrNull { runCatching { it.engineVersion }.getOrDefault(0) }
        }.getOrNull()
    }

    fun loadSafely(
        packFile: File,
        packageName: String? = null,
        provider: PrismEngineProvider? = discover(),
    ): ResolvedArchetype {
        if (provider == null) {
            return ResolvedArchetype(
                archetype = BaselineMd3eArchetype,
                diagnostic = "Shared PrismEngine runtime unavailable or ABI incompatible; using MD3E baseline",
            )
        }
        return runCatching { provider.loadArchetype(packFile, packageName) }.getOrElse { failure ->
            ResolvedArchetype(
                archetype = BaselineMd3eArchetype,
                diagnostic = "Shared PrismEngine failed (${failure.message ?: failure.javaClass.simpleName}); fell back to MD3E baseline",
            )
        }
    }
}
