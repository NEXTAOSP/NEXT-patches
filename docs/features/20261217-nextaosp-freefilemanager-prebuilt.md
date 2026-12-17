# NEXTAOSP 内置原版 FreeFileManager（支持用户独立更新）

- **日期**：2026-12-17
- **上游项目**：`https://github.com/cubewhy/FreeFileManager`
- **包名**：`dev.cubewhy.freefilemanager`
- **当前上游版本**：`v1.8.3`（`app-release.apk`，SHA-256: `131aecf06050140d3cd92c74732da39c2380b43aa2552974023db3197f07ae75`）
- **预构建仓库**：`NEXTAOSP/prebuilts_freefilemanager`（`17` 分支）

## 1. 关键设计（保证后续可直接覆盖更新）

在 `prebuilts/freefilemanager/Android.bp` 中采用以下配置：

```bp
android_app_import {
    name: "FreeFileManager",
    apk: "FreeFileManager.apk",
    presigned: true,
    preprocessed: true,
    dex_preopt: {
        enabled: false,
    },
    product_specific: true,
}
```

- `presigned: true`：保留上游签名，不经 ROM key 重签，后续安装上游新版 APK 不会报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`。
- `preprocessed: true` + `dex_preopt: { enabled: false }`：防止构建期二次处理破坏 APK v2/v3 签名或剥离 dex。
- `product_specific: true`：安装至 `/product/app/FreeFileManager`，不覆盖系统 SAF 必需的 `DocumentsUI`。

## 2. 源码树接入方式

### 2.1 Manifest 接入（二选一）

- **方式 A（推荐，写入主清单）**：在 `NEXTAOSP/manifest` 的 `snippets/voltage.xml` 中新增：
  ```xml
  <project path="prebuilts/freefilemanager" name="prebuilts_freefilemanager" remote="vos" />
  ```
- **方式 B（Local Manifest）**：将本仓库 `local_manifests/next-freefilemanager.xml` 复制到源码树的 `.repo/local_manifests/`，然后 `repo sync prebuilts/freefilemanager`。

### 2.2 产品包接入

在 `NEXTAOSP/vendor_voltage` 的 `config/packages.mk` 中 `PRODUCT_PACKAGES +=` 列表新增：

```makefile
PRODUCT_PACKAGES += \
    FreeFileManager
```

### 2.3 拉取/同步原版 APK 二进制

`NEXTAOSP/prebuilts_freefilemanager`（`17` 分支）已配置：
- `.github/workflows/sync-upstream.yml`：自动从 `cubewhy/FreeFileManager` Releases 拉取原版 `app-release.apk` 并提交为 `FreeFileManager.apk`。
- `update.sh`：本地也可运行 `bash prebuilts/freefilemanager/update.sh` 同步最新版本并记录 `VERSION` / `SHA256SUMS`。
