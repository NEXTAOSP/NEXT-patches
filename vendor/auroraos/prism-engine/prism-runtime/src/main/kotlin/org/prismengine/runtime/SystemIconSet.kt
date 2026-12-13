// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.json.*
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * A parsed global icon set ready to be attached to a `.prism` pack.
 *
 * [spec] is the `system/icons.json` document (`<pkg>/<drawable>` and app-package maps), and
 * [resources] are content-addressed bitmaps in the same `resources/<sha256>.<ext>` form every other
 * pack resource uses. The [report] lists entries that were skipped so the Studio can show them.
 */
data class SystemIconSet(
    val spec: SystemIconsSpec,
    val resources: Map<String, ByteArray>,
    val report: List<String> = emptyList(),
)

/**
 * Imports a *global icon set* from a plain ZIP, the same way uwuAOSP's PUI ships one static icon
 * library — except the result is a data-driven Prism pack resource, so it can be swapped at runtime
 * without flashing an RRO.
 *
 * Accepted layout (either explicit or convention based, explicit wins):
 *
 * ```
 * icons.json                              # optional: {"system": {"<pkg>/<drawable>": "path"}, "launcher": {"<pkg>": "path"}}
 * system/<pkg>/<drawable>.png|webp        # system drawable overrides
 * launcher/<pkg>.png|webp                 # launcher icon overrides
 * ```
 *
 * Only PNG/WebP is accepted; SVG/XML is deliberately rejected because AOSP's
 * `ResourcesImpl.loadDrawable` hook only decodes static bitmaps (a pack must not be able to inject
 * executable or attribute-resolving XML into every process).
 */
object SystemIconSetImporter {
    private const val MAX_ENTRIES = 2048
    private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 32 * 1024 * 1024
    private const val MAX_ICONS = 512

    private val PACKAGE = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+")
    private val DRAWABLE = Regex("[a-zA-Z_][a-zA-Z0-9_]*")
    private val SYSTEM_PATH = Regex("system/($PACKAGE)/($DRAWABLE)\\.(png|webp)")
    private val LAUNCHER_PATH = Regex("launcher/($PACKAGE)\\.(png|webp)")

    fun read(input: InputStream): SystemIconSet {
        val entries = readEntries(input)
        val report = mutableListOf<String>()
        val system = linkedMapOf<String, String>()
        val launcher = linkedMapOf<String, String>()

        val manifest = entries["icons.json"]?.let { raw ->
            runCatching { PackJson.parseToJsonElement(raw.decodeToString()).jsonObject }
                .getOrElse { throw IllegalArgumentException("icons.json 不是合法 JSON") }
        }
        if (manifest != null) {
            manifest["system"]?.jsonObject?.forEach { (key, value) ->
                val path = value.jsonPrimitive.content
                require(key.length <= 160 && key.count { it == '/' } == 1) { "无效的系统图标键：$key" }
                val (pkg, drawable) = key.split('/', limit = 2)
                require(PACKAGE.matches(pkg) && DRAWABLE.matches(drawable)) { "无效的系统图标键：$key" }
                require(entries.containsKey(path)) { "icons.json 引用了不存在的文件：$path" }
                system[key] = path
            }
            manifest["launcher"]?.jsonObject?.forEach { (pkg, value) ->
                val path = value.jsonPrimitive.content
                require(PACKAGE.matches(pkg)) { "无效的桌面图标包名：$pkg" }
                require(entries.containsKey(path)) { "icons.json 引用了不存在的文件：$path" }
                launcher[pkg] = path
            }
            entries.keys.filterNot { it in system.values || it in launcher.values || it == "icons.json" }
                .forEach { report += "未使用：$it" }
        } else {
            entries.keys.forEach { path ->
                SYSTEM_PATH.matchEntire(path)?.let { match ->
                    val key = "${match.groupValues[1]}/${match.groupValues[2]}"
                    system.putIfAbsent(key, path)
                    return@forEach
                }
                LAUNCHER_PATH.matchEntire(path)?.let { match ->
                    launcher.putIfAbsent(match.groupValues[1], path)
                    return@forEach
                }
                report += "忽略：$path"
            }
        }

        require(system.size <= MAX_ICONS && launcher.size <= MAX_ICONS) { "图标数量超出上限（各 ${MAX_ICONS}）" }
        require(system.isNotEmpty() || launcher.isNotEmpty()) { "图标包为空：没有 system/ 或 launcher/ 条目" }

        val resources = mutableMapOf<String, ByteArray>()
        var total = 0L
        fun stage(path: String): String {
            val extension = path.substringAfterLast('.', "").lowercase()
            require(extension == "png" || extension == "webp") { "只支持 PNG/WebP：$path" }
            val bytes = requireNotNull(entries[path])
            require(bytes.size <= MAX_IMAGE_BYTES) { "图标过大：$path" }
            require(staticMedia(bytes, extension)) { "图标格式无效：$path" }
            total += bytes.size
            require(total <= MAX_TOTAL_BYTES) { "图标包超过 32 MiB" }
            val name = "resources/${sha256(bytes)}.$extension"
            resources[name] = bytes
            return name
        }

        val systemMap = system.mapValues { (_, path) -> stage(path) }
        val launcherMap = launcher.mapValues { (_, path) -> stage(path) }
        report += "已映射系统图标 ${systemMap.size} 个，桌面图标 ${launcherMap.size} 个"
        return SystemIconSet(
            spec = SystemIconsSpec(system = systemMap, launcher = launcherMap),
            resources = resources,
            report = report,
        )
    }

    private fun readEntries(input: InputStream): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                require(entries.size < MAX_ENTRIES) { "图标包条目过多" }
                val name = entry.name.replace('\\', '/')
                require(name.none { it == '\u0000' } && !name.startsWith("/") && ".." !in name.split('/')) {
                    "图标包包含非法路径：$name"
                }
                require(entries.put(name, zip.readBytesBounded(MAX_IMAGE_BYTES + 64 * 1024, total)) == null) {
                    "图标包包含重复条目：$name"
                }
                total += entries.getValue(name).size
                require(total <= MAX_TOTAL_BYTES) { "图标包超过 32 MiB" }
            }
        }
        return entries
    }

    private fun ZipInputStream.readBytesBounded(limit: Int, consumed: Long): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val count = read(chunk)
            if (count < 0) break
            total += count
            require(total <= limit) { "单个图标超过 4 MiB" }
            require(consumed + total <= MAX_TOTAL_BYTES) { "图标包超过 32 MiB" }
            buffer.write(chunk, 0, count)
        }
        return buffer.toByteArray()
    }
}
