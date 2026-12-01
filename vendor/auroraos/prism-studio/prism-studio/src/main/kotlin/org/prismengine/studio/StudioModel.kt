// SPDX-License-Identifier: Apache-2.0
package org.prismengine.studio

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import org.prismengine.bridge.PrismSystemBridge
import org.prismengine.importers.MtzToPrismConverter
import org.prismengine.runtime.*

internal const val METRO_ASSET = "win10-metro.prism"
private const val MAX_IMPORT_BYTES = 32L * 1024 * 1024
private const val BASELINE_ASSET = "md3-expressive.prism"

internal enum class MixSource { Default, Metro, Imported }

internal data class StudioState(
    val snapshot: PackSnapshot = PackSnapshot(),
    val ready: Boolean = false,
    val message: String? = null,
    val importReport: String? = null,
    val mixDonor: PrismPack? = null,
)

internal class StudioModel(private val app: Application) : AndroidViewModel(app) {
    private val session = PackSession(PrismThemePublication.sessionDirectory(app))
    private val systemBridge = PrismSystemBridge(app)
    private val imports = File(app.cacheDir, "prism-import")
    private val settings = app.getSharedPreferences("studio", 0)
    private val writes = Mutex()
    private val mutableState = MutableStateFlow(StudioState())
    val state = mutableState.asStateFlow()
    private var subscription: PackSubscription? = null
    private var baseline: PrismPack? = null
    private var metro: PrismPack? = null

    var section: String
        get() = settings.getString("section", "themes") ?: "themes"
        set(value) { settings.edit().putString("section", value).apply() }

    init {
        run("启动") {
            baseline = app.assets.open(BASELINE_ASSET).use { PackIo.import(it, imports) }
            metro = app.assets.open(METRO_ASSET).use { PackIo.import(it, imports) }
            subscription = PackSubscription(session) {
                viewModelScope.launch {
                    writes.withLock {
                        val latest = withContext(Dispatchers.IO) { session.load() }
                        val existing = mutableState.value
                        val previous = existing.snapshot
                        if (!latest.matches(previous) &&
                            !(latest.pack == null && latest.diagnostic == null && previous.diagnostic != null)) {
                            mutableState.value = existing.copy(snapshot = latest)
                        }
                    }
                }
            }
            StudioState(session.load(), ready = true)
        }
    }

    fun baseline() = run("恢复默认") { it.copy(snapshot = publish(session.reset()), message = "已启用 MD3 Expressive", importReport = null) }

    fun demo() = run("启用示范主题") {
        it.copy(snapshot = publish(session.activate(requireNotNull(metro))), message = "已启用 Metro · Panorama", importReport = null)
    }

    fun loadMixDonor(uri: Uri) = run("读取混搭来源") {
        val source = requireNotNull(app.contentResolver.openInputStream(uri)) { "无法打开主题包" }
        val donor = source.use { PackIo.import(it, imports) }
        it.copy(mixDonor = donor, message = "已读取 ${donor.manifest.name}，请选择要应用的单项")
    }

    fun mix(component: ThemeComponent, source: MixSource) = run("混搭主题") {
        val current = it.snapshot.pack ?: requireNotNull(baseline)
        val donor = requireNotNull(when (source) {
            MixSource.Default -> baseline
            MixSource.Metro -> metro
            MixSource.Imported -> it.mixDonor
        })
        val mixed = current.withComponentFrom(component, donor)
        it.copy(
            snapshot = publish(session.activate(mixed)),
            message = "已应用 ${donor.manifest.name} 的${componentLabel(component)}",
            importReport = null,
        )
    }

    fun edit(pack: String, id: String, value: JsonPrimitive?) = run("保存属性") {
        val current = it.snapshot.pack
        if (current == null || current.manifest.id != pack) return@run it
        if (value != null && current.value(id) == value) return@run it
        val updated = if (value == null) current.resetProperty(id) else current.withProperty(id, value)
        it.copy(snapshot = publish(session.activate(updated)), message = null)
    }

    fun import(uri: Uri) = run("导入主题") {
        imports.mkdirs()
        val staged = File.createTempFile("prism-pick-", ".tmp", imports)
        val convertedOut = File.createTempFile("prism-mtz-", ".prism", imports)
        try {
            val source = requireNotNull(app.contentResolver.openInputStream(uri)) { "无法打开文件" }
            source.use { input ->
                staged.outputStream().use { out ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_IMPORT_BYTES) { "导入文件超过 32 MiB" }
                        out.write(buffer, 0, count)
                    }
                }
            }
            if (MtzToPrismConverter.isMtzArchive(staged)) {
                val converted = MtzToPrismConverter.convertFile(staged, convertedOut)
                val active = publish(session.activate(converted.pack))
                it.copy(
                    snapshot = active,
                    message = "已转换小米主题 ${converted.pack.manifest.name}",
                    importReport = converted.report.summaryText(),
                )
            } else {
                val pack = staged.inputStream().use { PackIo.import(it, imports) }
                val loaded = publish(session.activate(pack))
                it.copy(
                    snapshot = loaded,
                    message = "已导入 ${pack.manifest.name}",
                    importReport = null,
                )
            }
        } finally {
            staged.delete()
            convertedOut.delete()
        }
    }

    private fun publish(snapshot: PackSnapshot): PackSnapshot {
        val pack = snapshot.pack
        if (pack != null) {
            systemBridge.apply(pack)
        } else {
            systemBridge.restoreDefaults()
        }
        app.contentResolver.notifyChange(PrismThemePublication.activeUri, null, 0)
        return snapshot
    }

    fun export(uri: Uri) = run("导出主题") {
        val pack = it.snapshot.pack ?: requireNotNull(baseline)
        val output = requireNotNull(app.contentResolver.openOutputStream(uri, "wt")) { "无法写入文件" }
        output.use { stream -> PackIo.export(pack, stream) }
        it.copy(message = "已导出 ${pack.manifest.name}")
    }

    private fun run(action: String, update: (StudioState) -> StudioState) {
        viewModelScope.launch {
            writes.withLock {
                val current = mutableState.value
                mutableState.value = try {
                    withContext(Dispatchers.IO) { update(current) }
                } catch (failure: Exception) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    current.copy(message = "${action}失败 · ${failure.message ?: failure.javaClass.simpleName}")
                }
            }
        }
    }

    override fun onCleared() {
        subscription?.close()
    }
}

internal fun componentLabel(component: ThemeComponent): String = when (component) {
    ThemeComponent.Layout -> "布局"
    ThemeComponent.Motion -> "动效"
    ThemeComponent.Appearance -> "外观"
}
