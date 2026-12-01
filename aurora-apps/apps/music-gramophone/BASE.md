# music — 音乐播放器

| 项 | 内容 |
|----|------|
| 基座 | Gramophone（FoedusProgramme/Gramophone，2333★，极活跃） |
| 上游 | https://github.com/FoedusProgramme/Gramophone.git |
| license | GPL-3.0 |
| 构建 | `setup-app.sh music` → `./gradlew assembleRelease` |

## 为什么不是 XiangsuPlayerHQ

- r3n011/XiangsuPlayerHQ 是 theovilardo/PixelPlayer 的个人魔改 fork（云源脚本、token 混淆、
  AI 播放列表等重功能），不适合做系统基座；其 Material You + 毛玻璃观感作为 UI 参照。
- Gramophone：Compose + M3 + Media3 + taglib，功能聚焦本地（专辑/艺术家/文件夹、歌词、
  播放队列、蓝牙耳机控制、小部件）。

## 改造要点

- 全 Compose：直接接 AuroraKit（AuroraTheme + auroraGlass 播放页 + FloatingBottomBar）。
- 图标走 `icons/` 管线。

## 验收

- 本地扫描、后台播放（MediaSession）、耳机线控、播放队列、歌词不回归。

## 打样记录（2026-10-08，已验证）

基线构建跑通，产物 `upstream/app/build/outputs/apk/debug/Gramophone-1.1.2-debug.apk`。

### 构建环境（本机一次性准备）

| 依赖 | 位置 | 说明 |
|------|------|------|
| JDK 21 完整版 | `/mnt/data/tools/jdk-21.0.12.1+1` | 系统 java-21-zulu 是 JRE（无 javac）不可用 |
| Android SDK | `/mnt/data/android-sdk`（`~/Android/Sdk` 软链） | 原 `~/Android/Sdk` 是断链；装了 cmdline-tools/latest、platforms;android-37.0+36、build-tools;37.0.0+36、platform-tools、ndk;28.2、cmake;3.22.1 |
| Gradle | wrapper 9.4.1 自动下载 | 代理走 `~/.gradle/gradle.properties`（127.0.0.1:7890） |
| submodule | media3（620M, nift4/media gramophone 分支）、libusb-cmake、farbot | **`--depth=1` clone 后必须 `git submodule update --init --recursive --depth=1`** |

### 本地配置（不入 git）

`upstream/package.properties`：
```
releaseType=Release
appIdOverride=org.auroraos.music
```

### 构建

```bash
cd aurora-apps/apps/music/upstream
export JAVA_HOME=/mnt/data/tools/jdk-21.0.12.1+1 ANDROID_HOME=/mnt/data/android-sdk
./gradlew :app:assembleDebug   # 首次 10+ 分钟，之后增量
```

### Aurora 补丁（patches/0001-aurora-frosted-floating-player.patch，纯文本）

1. **悬浮胶囊迷你播放器**：`activity_main.xml` PlayerBottomSheet 加 10/10/12dp 边距 + `#B3222226` 半透明底；`themes.xml` BottomPlayerCornerShape 0dp→28dp。
2. **毛玻璃**：`PlayerBottomSheet.kt` 对 fragmentContainer（sheet 背后内容）施加 RenderEffect blur(24dp)；COLLAPSED 开、EXPANDED/HALF_EXPANDED 关（全屏播放页不糊）。Android 12+ 生效。
3. **统一图标**：`ic_launcher_foreground.xml`（含 xmas debug 变体）换 Aurora tonal 音符 glyph（#7A0E58 on #FFD8EC 容器，进文本补丁）；legacy webp（含 xmas）由 `setup-app.sh` 从 `icons/out/music/round.png` 生成拷贝（**二进制不走 diff**）。注意 `app/src/debug/AndroidManifest.xml` 会把 debug 图标覆盖成 xmas 变体。

### 重放

```bash
bash aurora-apps/setup-app.sh music   # clone + submodule + 打补丁（幂等）
```

### 待办

- [ ] 真机验证毛玻璃观感与手势性能（RenderEffect 对大 view 树有 GPU 开销）
- [ ] release 签名构建 + 收产物到 devices/.../prebuilts/aurora-apps/
- [ ] Haze 版 AuroraKit 接入 Compose 侧（PickerActivity 等纯 Compose 界面）
