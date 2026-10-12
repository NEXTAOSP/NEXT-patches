#!/usr/bin/env python3
"""Add Voltage-style "Allow Network permission" to InstallerX install confirm.

Voltage PackageInstaller treats INTERNET as a special runtime permission.
On a new install that requests INTERNET, a checkbox (default on) feeds
PackageInstaller.SessionParams.setPermissionState(). Unchecked → DENIED;
checked / omitted → PermissionService.shouldAutoGrant grants INTERNET.

MARKER: AuroraOS: allow network permission
"""
from __future__ import annotations

import sys
from pathlib import Path

MARKER = "AuroraOS: allow network permission"


def patch_file(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    if new in text:
        print(f"[installerx] already patched {path}")
        return
    if old not in text:
        raise SystemExit(f"[installerx] anchor missing in {path}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")
    print(f"[installerx] patched {path}")


CONFIG_OLD = """    val installFlags: Int = 0,
    val bypassBlacklistInstallSetByUser: Boolean = false,"""

CONFIG_NEW = """    val installFlags: Int = 0,
    // AuroraOS: allow network permission (Voltage INTERNET special runtime perm)
    val allowInternetPermission: Boolean = true,
    val bypassBlacklistInstallSetByUser: Boolean = false,"""

SESSION_OLD = """    applyInstallReasonAndPackageSource(
        config = config,
        metadata = metadata,
        respectPlatformInstallPolicy = respectPlatformInstallPolicy
    )
}"""

SESSION_NEW = """    applyInstallReasonAndPackageSource(
        config = config,
        metadata = metadata,
        respectPlatformInstallPolicy = respectPlatformInstallPolicy
    )
    // AuroraOS: allow network permission
    // Voltage auto-grants INTERNET unless the installer sets DENIED.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        !config.allowInternetPermission
    ) {
        setPermissionState(
            Manifest.permission.INTERNET,
            PackageInstaller.SessionParams.PERMISSION_STATE_DENIED
        )
    }
}"""

STRING_EN_OLD = """    <string name="installer_prepare_install_empty">Please select at least one package</string>"""
STRING_EN_NEW = """    <string name="installer_prepare_install_empty">Please select at least one package</string>
    <!-- AuroraOS: allow network permission (Voltage PackageInstaller checkbox) -->
    <string name="allow_network_permission_checkbox">Allow Network permission</string>"""

STRING_ZH_OLD = """    <string name="installer_prepare_install_empty">请至少选择一个安装包</string>"""
STRING_ZH_NEW = """    <string name="installer_prepare_install_empty">请至少选择一个安装包</string>
    <!-- AuroraOS: allow network permission -->
    <string name="allow_network_permission_checkbox">允许网络权限</string>"""

DIALOG_IMPORT_OLD = """import android.os.Build
import androidx.compose.animation.AnimatedVisibility"""

DIALOG_IMPORT_NEW = """import android.Manifest
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role"""

DIALOG_CHIP_OLD = """                item {
                    AnimatedVisibility(
                        visible = showChips,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {"""

DIALOG_CHIP_NEW = """                item {
                    val requestsInternet = listOf(entityToInstall, primaryEntity)
                        .filterIsInstance<AppEntity.BaseEntity>()
                        .any { Manifest.permission.INTERNET in (it.permissions ?: emptyList()) }
                    val showNetworkPerm = requestsInternet && currentPackage.installedAppInfo == null
                    // AuroraOS: allow network permission
                    if (showNetworkPerm) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .toggleable(
                                    value = config.allowInternetPermission,
                                    role = Role.Checkbox,
                                    onValueChange = { checked ->
                                        viewModel.updateConfig { it.copy(allowInternetPermission = checked) }
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = config.allowInternetPermission,
                                onCheckedChange = null
                            )
                            Text(
                                text = stringResource(R.string.allow_network_permission_checkbox),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
                item {
                    AnimatedVisibility(
                        visible = showChips,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {"""

MIUIX_MANIFEST_OLD = """import android.content.ClipData
import android.os.Build"""

MIUIX_MANIFEST_NEW = """import android.Manifest
import android.content.ClipData
import android.os.Build"""

MIUIX_WIDGET_OLD = """import com.rosan.installer.ui.page.miuix.widgets.MiuixInfoChipGroup
import com.rosan.installer.ui.page.miuix.widgets.MiuixInstallerTipCard
import com.rosan.installer.ui.page.miuix.widgets.MiuixNavigationItemWidget"""

MIUIX_WIDGET_NEW = """import com.rosan.installer.ui.page.miuix.widgets.MiuixCheckboxWidget
import com.rosan.installer.ui.page.miuix.widgets.MiuixInfoChipGroup
import com.rosan.installer.ui.page.miuix.widgets.MiuixInstallerTipCard
import com.rosan.installer.ui.page.miuix.widgets.MiuixNavigationItemWidget"""

MIUIX_CARD_OLD = """                        else -> {}
                    }
                }
            }
        }

        item {
            AnimatedVisibility(
                visible = (rawBaseEntity != null) && isExpanded,"""

MIUIX_CARD_NEW = """                        else -> {}
                    }
                }
            }
        }

        item {
            val requestsInternet = listOf(entityToInstall, primaryEntity, rawBaseEntity)
                .filterIsInstance<AppEntity.BaseEntity>()
                .any { Manifest.permission.INTERNET in (it.permissions ?: emptyList()) }
            val showNetworkPerm = requestsInternet && currentPackage.installedAppInfo == null
            // AuroraOS: allow network permission
            if (showNetworkPerm) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    colors = miuixSheetCardColors()
                ) {
                    MiuixCheckboxWidget(
                        title = stringResource(R.string.allow_network_permission_checkbox),
                        checked = config.allowInternetPermission,
                        onCheckedChange = { checked ->
                            viewModel.updateConfig { it.copy(allowInternetPermission = checked) }
                        }
                    )
                }
            }
        }

        item {
            AnimatedVisibility(
                visible = (rawBaseEntity != null) && isExpanded,"""


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_installerx_internet_permission.py <InstallerX-Revived root>")
    root = Path(sys.argv[1])
    patch_file(
        root / "app/src/main/java/com/rosan/installer/domain/settings/model/config/ConfigModel.kt",
        CONFIG_OLD,
        CONFIG_NEW,
    )
    patch_file(
        root / "app/src/main/java/com/rosan/installer/data/engine/executor/appinstaller/SessionParamsExt.kt",
        SESSION_OLD,
        SESSION_NEW,
    )
    patch_file(
        root / "app/src/main/res/values/strings.xml",
        STRING_EN_OLD,
        STRING_EN_NEW,
    )
    zh = root / "app/src/main/res/values-zh-rCN/strings.xml"
    if zh.exists():
        patch_file(zh, STRING_ZH_OLD, STRING_ZH_NEW)
    patch_file(
        root / "app/src/main/java/com/rosan/installer/ui/page/main/installer/dialog/inner/InstallPrepareDialog.kt",
        DIALOG_IMPORT_OLD,
        DIALOG_IMPORT_NEW,
    )
    patch_file(
        root / "app/src/main/java/com/rosan/installer/ui/page/main/installer/dialog/inner/InstallPrepareDialog.kt",
        DIALOG_CHIP_OLD,
        DIALOG_CHIP_NEW,
    )
    miuix = root / "app/src/main/java/com/rosan/installer/ui/page/miuix/installer/sheetcontent/InstallPrepareContent.kt"
    if miuix.exists():
        patch_file(miuix, MIUIX_MANIFEST_OLD, MIUIX_MANIFEST_NEW)
        patch_file(miuix, MIUIX_WIDGET_OLD, MIUIX_WIDGET_NEW)
        patch_file(miuix, MIUIX_CARD_OLD, MIUIX_CARD_NEW)


if __name__ == "__main__":
    main()
