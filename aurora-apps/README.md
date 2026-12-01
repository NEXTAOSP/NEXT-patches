# Aurora 基础应用套件

AuroraAOSP 系统基础应用的**构建现场**：10 个应用的开源基座、本地补丁、共享 UI 库（AuroraKit）、统一图标。

选型决策与理由见 [`docs/features/20261007-aurora-basicsuite.md`](../docs/features/20261007-aurora-basicsuite.md)（真相源）。ROM 接入（预装、PRODUCT_PACKAGES）完成后再由 apply 链管理；本目录本身**不是** apply 链的一部分。

## 布局

| 路径 | 内容 |
|------|------|
| `AuroraKit/` | 共享 Compose 库：M3 动态取色主题 + Haze 毛玻璃 + 悬浮底栏 |
| `apps/<name>/upstream/` | 基座 clone（`.gitignore` 掉，不入本仓 git） |
| `apps/<name>/patches/` | 我们对基座的改动（unified diff，可重放） |
| `apps/<name>/BASE.md` | 基座 URL / license / 构建 / 已知功能差距 |
| `icons/` | 统一图标：`glyphs/*.svg` → `gen_icons.py` 生成全套 adaptive icon |
| `setup-app.sh` | clone + 打补丁入口 |

## 10 个应用与基座

| name（目录名） | 应用 | 基座 |
|----------------|------|------|
| `dialer` | 电话 | LineageOS Dialer（走 `source/` 树构建，不在此 clone） |
| `contacts` | 通讯录 | LineageOS Contacts（同上） |
| `messaging` | 短信 | LineageOS Messaging（同上） |
| `clock` | 时钟 | [FossifyOrg/Clock](https://github.com/FossifyOrg/Clock) |
| `calculator` | 计算器 | [sosauce/Vanilla](https://github.com/sosauce/Vanilla)（M3 Expressive；OpenCalc/Multi-Calculator 归档 apps/calculator-*） |
| `calendar` | 日历 | [Etar-Group/Etar-Calendar](https://github.com/Etar-Group/Etar-Calendar) |
| `weather` | 天气 | [breezy-weather/breezy-weather](https://github.com/breezy-weather/breezy-weather) |
| `gallery` | 图库 | [FossifyOrg/Gallery](https://github.com/FossifyOrg/Gallery) |
| `files` | 文件管理器 | [zhanghai/MaterialFiles](https://github.com/zhanghai/materialfiles) |
| `music` | 音乐 | [PixelPlayerHQ/PixelPlayerOSS](https://github.com/PixelPlayerHQ/PixelPlayerOSS)（GPL-3.0；原 Gramophone 基座与 ROM 预装"留声机"同源，归档于 `apps/music-gramophone/`） |

电话/通讯录/短信**不换栈**：开源独立拨号器（Fossify/Koler/ConnectYou）都不支持 IMS 运营商视频通话（VT），功能第一，故保留 ROM 内 Lineage 栈，只做 AuroraKit 风格化（RRO overlay + 局部改造）。

## 用法

```bash
# 1. clone 基座并打上我们的补丁（proxy 自动走 scripts/proxy-env.sh）
bash aurora-apps/setup-app.sh clock

# 2. 构建（首次会下载 Gradle 依赖，需代理）
cd aurora-apps/apps/clock/upstream && ./gradlew assembleRelease

# 3. 图标（全套统一）
python3 aurora-apps/icons/gen_icons.py
```

产物 APK 之后统一收到 `devices/nubia/cerro/prebuilts/aurora-apps/<name>/`。

## 构建环境（2026-10-08 music 打样验证过）

```bash
export JAVA_HOME=/mnt/data/tools/jdk-21.0.12.1+1   # 系统 java-21-zulu 是 JRE，不能用于编译
export ANDROID_HOME=/mnt/data/android-sdk           # 含 platforms;37.0/36、bt 37/36、ndk;28.2、cmake;3.22.1
```

- Gradle 代理走 `~/.gradle/gradle.properties`（127.0.0.1:7890）。
- 基座 clone 用 `--depth=1` + submodule init（`setup-app.sh` 已内置）。
- 部分基座（如 Gramophone）要求本地 `package.properties`，见各 `apps/<name>/BASE.md`。
- 补丁只收文本改动；二进制（图标/字体）由 `setup-app.sh` 从 `icons/out/` 拷贝。

## 硬性约定

- **功能不缩水**：换肤不得砍功能；基座已有的能力（MMS、VT、CalDAV、回收站……）必须保持可用。
- **Haze API 只进 AuroraKit**：应用代码只准用 `auroraGlass()` / `FloatingBottomBar()` 包装层，方便 Haze 升级。
- **每个应用的新改动都进 `apps/<name>/patches/`**，`upstream/` 保持可被 `setup-app.sh` 重新 clone + 重放。
- license 均为 GPL-3/LGPL-3/Apache-2.0，预装合规；各 `BASE.md` 里保留上游版权声明。
