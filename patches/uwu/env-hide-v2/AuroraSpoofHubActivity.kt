/*
 * Copyright (C) 2026 The AuroraAOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.uwuaosp.settingsext.attestation

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.uwuaosp.compose.widget.preference.PreferenceRow
import org.uwuaosp.compose.widget.preference.SettingsSection
import org.uwuaosp.compose.widget.preference.SwitchPreferenceRow
import org.uwuaosp.compose.widget.scaffold.SettingsScaffold
import org.uwuaosp.compose.widget.ui.SettingsFooter
import org.uwuaosp.settingsext.SettingsExtTheme
import org.uwuaosp.settingsext.apppicker.AppSelectionActivity

/**
 * Unified Environment Hide & Spoofing Hub for AuroraAOSP.
 * Merges VoltageOS Spoofing structure (Integrity / Per-App / Hidden) with Aurora's
 * Keybox, PIF, HideAppList, HideDeveloperStatus, and Proxy-style Whitelist/Blacklist
 * per-app Bionic environment hiding.
 */
class AuroraSpoofHubActivity : ComponentActivity() {
    private var refreshToken by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettingsExtTheme {
                AuroraSpoofHubScreen(
                    refreshToken = refreshToken,
                    onNavigateUp = { finish() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshToken += 1
    }
}

@Composable
private fun AuroraSpoofHubScreen(
    refreshToken: Int,
    onNavigateUp: () -> Unit,
) {
    val context = LocalContext.current
    var cfg by remember(refreshToken) { mutableStateOf(AuroraEnvHideConfig.load(context)) }
    var spoofCfg by remember(refreshToken) { mutableStateOf(AuroraAppSpoofConfig.load(context)) }
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    val hideDevCount = remember(refreshToken) { HideDeveloperStatusSecureSettings.getPackages(context).size }
    val hideAppCount = remember(refreshToken) { HideAppListSecureSettings.getPackages(context).size }

    fun updateCfg(next: AuroraEnvHideConfig.Config) {
        cfg = next
        AuroraEnvHideConfig.save(context, next)
    }

    fun updateSpoofCfg(next: AuroraAppSpoofConfig.Config) {
        spoofCfg = next
        AuroraAppSpoofConfig.save(context, next)
    }

    fun forceStopPackages(packages: Collection<String>) {
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        packages.forEach { pkg ->
            runCatching {
                am.javaClass.getMethod("forceStopPackage", String::class.java).invoke(am, pkg)
            }
        }
    }

    val perAppSpoofPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val pkg = result.data?.getStringExtra(AppSelectionActivity.EXTRA_RESULT_PACKAGE)
        if (!pkg.isNullOrBlank()) {
            val preset = AuroraAppSpoofConfig.PRESETS[selectedPresetIdx]
            AuroraAppSpoofConfig.setPackagePreset(context, pkg, preset)
            spoofCfg = AuroraAppSpoofConfig.load(context)
            forceStopPackages(listOf(pkg))
        }
    }

    SettingsScaffold(
        title = "环境隐藏与伪装",
        onNavigateUp = onNavigateUp,
    ) {
        // Section 1: Native Bionic Environment Hide (Whitelist / Blacklist + Proxy-style App List)
        SettingsSection(title = "原生环境隐藏（Bionic）") {
            item {
                SwitchPreferenceRow(
                    title = "启用原生环境隐藏",
                    summary = if (cfg.enabled) {
                        val modeText = if (cfg.mode == AuroraEnvHideConfig.MODE_WHITELIST) "白名单模式" else "黑名单模式"
                        "$modeText · 已选 ${cfg.packages.size} 个应用"
                    } else {
                        "已关闭（所有应用保持原始原生环境）"
                    },
                    checked = cfg.enabled,
                    onCheckedChange = { updateCfg(cfg.copy(enabled = it)) },
                )
            }
            item {
                val isWhitelist = cfg.mode == AuroraEnvHideConfig.MODE_WHITELIST
                PreferenceRow(
                    title = "作用模式",
                    summary = if (isWhitelist) {
                        "白名单（推荐）：仅对已勾选应用生效，游戏零接触防封号"
                    } else {
                        "黑名单：对除已勾选排除应用外的所有三方应用生效"
                    },
                    onClick = {
                        val nextMode = if (isWhitelist) {
                            AuroraEnvHideConfig.MODE_BLACKLIST
                        } else {
                            AuroraEnvHideConfig.MODE_WHITELIST
                        }
                        val nextPkgs = if (nextMode == AuroraEnvHideConfig.MODE_BLACKLIST && cfg.packages.isEmpty()) {
                            AuroraEnvHideConfig.DEFAULT_GAME_EXCLUSIONS
                        } else {
                            cfg.packages
                        }
                        updateCfg(cfg.copy(mode = nextMode, packages = nextPkgs))
                    },
                )
            }
            item {
                val listLabel = if (cfg.mode == AuroraEnvHideConfig.MODE_WHITELIST) {
                    "选择生效应用（白名单）"
                } else {
                    "选择排除应用（黑名单）"
                }
                PreferenceRow(
                    title = listLabel,
                    summary = "已选择 ${cfg.packages.size} 个应用 · 勾选变更时将自动强行停止目标应用",
                    onClick = {
                        context.startActivity(
                            Intent(context, AppSelectionActivity::class.java)
                                .putExtra(
                                    AppSelectionActivity.EXTRA_SELECTION_MODE,
                                    AppSelectionActivity.SELECTION_MODE_AURORA_ENV_HIDE,
                                )
                                .putExtra(AppSelectionActivity.EXTRA_TITLE, listLabel),
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = "立即重启已选应用",
                    summary = "强行停止名单中的应用，使新的 Zygote 位掩码立刻生效",
                    onClick = { forceStopPackages(cfg.packages) },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Section 2: Fine-grained Bionic Filters (mounts/statfs OFF by default)
        SettingsSection(title = "过滤项微调") {
            item {
                SwitchPreferenceRow(
                    title = "/proc/cmdline 启动态对齐",
                    summary = "将 orange/unlocked 伪装为 green/locked，与 getprop 保持一致",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_CMDLINE),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_CMDLINE, it)) },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "SELinux 上下文与 VINTF 过滤",
                    summary = "过滤 *_contexts、*sepolicy.cil 与 VINTF 中的类原生关键字",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_SELINUX_VINTF),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_SELINUX_VINTF, it)) },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "隐藏 ROM 命名 RRO 与 maps 痕迹",
                    summary = "仅过滤目录列表与 /proc/self/maps，不阻断正常资源打开",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_RRO_MAPS),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_RRO_MAPS, it)) },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "敏感路径统一返回 ENOENT",
                    summary = "消除 faccessat/stat 的 EACCES 存在性侧信道",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_FACCESSAT_ENOENT),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_FACCESSAT_ENOENT, it)) },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "隐藏原生 ROM 属性",
                    summary = "对选中应用置空 ro.aurora.* / ro.uwu.* / ro.lineage.* / ro.modversion",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_PROPS),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_PROPS, it)) },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "分区表 / 挂载与 statfs 隐藏（可选）",
                    summary = "默认关闭。过滤 /proc/mounts、mountinfo 与 OverlayFS 魔数；支付宝通常无需开启",
                    checked = cfg.hasFlag(AuroraEnvHideConfig.BIT_MOUNTS_STATFS),
                    onCheckedChange = { updateCfg(cfg.withFlag(AuroraEnvHideConfig.BIT_MOUNTS_STATFS, it)) },
                )
            }
            item {
                SettingsFooter(
                    "白名单模式下，未勾选的应用（例如王者荣耀等反作弊游戏）拿到的位掩码恒为 0，不会经过任何 Bionic Hook 或 memfd 替换。"
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Section 3: VoltageOS Spoofing (Google Photos / Netflix / Per-App Device Spoof)
        SettingsSection(title = "应用机型伪装（VoltageOS）") {
            item {
                SwitchPreferenceRow(
                    title = "Google Photos 无限原画质备份",
                    summary = "仅对 Google Photos 伪装为 Pixel XL，不影响本机真实机型标识",
                    checked = spoofCfg.photosSpoof,
                    onCheckedChange = {
                        updateSpoofCfg(spoofCfg.copy(photosSpoof = it))
                        forceStopPackages(listOf("com.google.android.apps.photos"))
                    },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "Netflix 机型伪装",
                    summary = "为 Netflix 应用提供已认证的机型型号",
                    checked = spoofCfg.netflixSpoof,
                    onCheckedChange = {
                        updateSpoofCfg(spoofCfg.copy(netflixSpoof = it))
                        forceStopPackages(listOf("com.netflix.mediaclient"))
                    },
                )
            }
            item {
                SwitchPreferenceRow(
                    title = "启用逐应用机型伪装",
                    summary = if (spoofCfg.enabled) {
                        "已配置 ${spoofCfg.games.size} 个应用（解锁高帧率或特定机型特性）"
                    } else {
                        "已关闭"
                    },
                    checked = spoofCfg.enabled,
                    onCheckedChange = {
                        updateSpoofCfg(spoofCfg.copy(enabled = it))
                        forceStopPackages(spoofCfg.games.keys)
                    },
                )
            }
            item {
                val activePreset = AuroraAppSpoofConfig.PRESETS[selectedPresetIdx]
                PreferenceRow(
                    title = "当前伪装预设",
                    summary = "${activePreset.displayName} (${activePreset.props["MODEL"]}) · 点击切换预设",
                    onClick = {
                        selectedPresetIdx = (selectedPresetIdx + 1) % AuroraAppSpoofConfig.PRESETS.size
                    },
                )
            }
            item {
                val activePreset = AuroraAppSpoofConfig.PRESETS[selectedPresetIdx]
                PreferenceRow(
                    title = "添加应用到当前预设",
                    summary = "选择应用并伪装为 ${activePreset.displayName}（当前共 ${spoofCfg.games.size} 个）",
                    onClick = {
                        perAppSpoofPicker.launch(
                            Intent(context, AppSelectionActivity::class.java)
                                .putExtra(
                                    AppSelectionActivity.EXTRA_SELECTION_MODE,
                                    AppSelectionActivity.SELECTION_MODE_SINGLE_APP,
                                )
                                .putExtra(
                                    AppSelectionActivity.EXTRA_TITLE,
                                    "选择伪装为 ${activePreset.displayName} 的应用",
                                ),
                        )
                    },
                )
            }
            if (spoofCfg.games.isNotEmpty()) {
                item {
                    PreferenceRow(
                        title = "清空所有逐应用机型伪装",
                        summary = "移除全部 ${spoofCfg.games.size} 条规则并重启相关应用",
                        onClick = {
                            val affected = spoofCfg.games.keys.toList()
                            AuroraAppSpoofConfig.clearAllPackages(context)
                            spoofCfg = AuroraAppSpoofConfig.load(context)
                            forceStopPackages(affected)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Section 4: Merged Integrity & System Visibility (Keybox / PIF / HideAppList / HideDev)
        SettingsSection(title = "完整性与系统状态隐藏") {
            item {
                PreferenceRow(
                    title = "Keybox 与 Play Integrity（PIF）配置",
                    summary = "管理硬件证明 Keybox XML、PIF JSON 与 Keybox 排除名单",
                    onClick = {
                        context.startActivity(Intent(context, KeyAttestationSettingsActivity::class.java))
                    },
                )
            }
            item {
                PreferenceRow(
                    title = "隐藏开发者模式与 ADB 状态",
                    summary = if (hideDevCount == 0) "未配置应用" else "已对 $hideDevCount 个应用隐藏",
                    onClick = {
                        context.startActivity(
                            Intent(context, AppSelectionActivity::class.java).putExtra(
                                AppSelectionActivity.EXTRA_SELECTION_MODE,
                                AppSelectionActivity.SELECTION_MODE_HIDE_DEVELOPER_STATUS,
                            )
                        )
                    },
                )
            }
            item {
                PreferenceRow(
                    title = "隐藏应用列表（HideAppList）",
                    summary = if (hideAppCount == 0) "未隐藏应用" else "已隐藏 $hideAppCount 个应用",
                    onClick = {
                        context.startActivity(
                            Intent(context, AppSelectionActivity::class.java).putExtra(
                                AppSelectionActivity.EXTRA_SELECTION_MODE,
                                AppSelectionActivity.SELECTION_MODE_HIDE_APPLIST,
                            )
                        )
                    },
                )
            }
        }
    }
}
