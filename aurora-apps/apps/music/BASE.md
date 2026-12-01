# music — 音乐播放器

| 项 | 内容 |
|----|------|
| 基座 | **PixelPlayerOSS**（PixelPlayerHQ/PixelPlayerOSS，243★，2026-10 活跃） |
| 上游 | https://github.com/PixelPlayerHQ/PixelPlayerOSS.git |
| license | GPL-3.0（已上 F-Droid） |
| 包名 | `org.auroraos.music`（namespace 保持 `com.lostf1sh.pixelplayeross`，只改 applicationId） |
| 构建 | `setup-app.sh music` → `./gradlew :app:assembleDebug -Ppixelplayer.enableAbiSplits=false` |
| 补丁 | `patches/0001-aurora-frosted-floating-player.patch`（文本）；图标二进制由 setup-app.sh 部署 |

## 为什么换成 PixelPlayerOSS（2026-10-08 决策）

- 原 Gramophone 基座与 ROM 预装"留声机"**是同一个软件**（VoltageOS 内置 Gramophone），
  换肤版等于重复预装；且用户认为其功能偏少。
- 用户参考的 XiangsuPlayerHQ → 上游 PixelPlayerHQ/PixelPlayer（6632★，license "other" 非标准），
  官方同时维护 **PixelPlayerOSS**（GPL-3.0）：删除 Telegram/网易云/QQ/Gemini/Cast/Wear/Firebase 等
  闭源集成，保留本地 + 自托管（Navidrome/Subsonic/Jellyfin）。**"删混淆部分"官方已完成。**
- 功能对上需求：FFmpeg 全格式、无缝/交叉淡入、歌词（内嵌/.lrc/LRCLIB）、元数据编辑（MusicBrainz）、
  均衡器、统计、备份、Glance 小部件、纯 Compose M3 动态取色。
- Gramophone 版归档在 `apps/music-gramophone/`（含其 frosted patch，仅参考）。

## 构建环境

同 `aurora-apps/README.md`：JDK 21（`/mnt/data/tools/jdk-21.0.12.1+1`）、
`ANDROID_HOME=/mnt/data/android-sdk`。**上游把 daemon JVM 钉死 JetBrains Runtime
（`gradle/gradle-daemon-jvm.properties`，foojay 下载在本机代理下 400），补丁已删除该文件**，
daemon 走 JAVA_HOME。

## Aurora 补丁内容

1. **包名/品牌**：applicationId → `org.auroraos.music`；app_name → Music/音乐（含更名提示串）。
2. **毛玻璃（Haze 1.6.10）**：
   - 新文件 `ui/AuroraGlass.kt`：`rememberAuroraHazeState / auroraHazeSource / auroraHaze`
     （AuroraKit GlassSurface.kt 的镜像；Haze API 只进这一个文件）。
   - `MainActivity`：内容 Box 标 hazeSource；悬浮导航栏 Surface 挂 auroraHaze +
     containerColor alpha 0.32（折叠导航栏在列表上磨砂）。
   - `UnifiedPlayerSheetV2`：新增 `auroraHazeState` 参数；**折叠态（迷你播放器）磨砂 +
     背景 alpha 0.35；展开态全屏播放页保持实底**。
3. **图标**：双层 webp adaptive（`ic_launcher_foreground/background.webp`）+ round + xmas，
   全部由 `setup-app.sh` 从 `icons/out/music/` 按名部署（二进制不走 diff）。

## 验证记录（2026-10-08，NX721J / VoltageOS 17）

- 基线 APK 安装即用，10 步向导走完，aurora-test 正常播放，悬浮底栏观感良好。
- Aurora 定制版待本轮回归（毛玻璃观感 + 播放回归）。

## 已知问题 / 待办

- [ ] 设置页"可拖动毛玻璃预览"不渲染（四滑杆与圆角预览正常）——见 TROUBLESHOOTING 2026-10-08 第二条第 3 款
- [x] 毛玻璃配置化：模糊/透明度/亮度/莫奈四滑杆（设置 > 外观 > 导航栏圆角页）
- [x] 悬浮控件全覆盖：底栏/迷你播放器/撤销条/顶栏四按钮（自绘 40dp 玻璃，尺寸=视觉）
- [ ] release 构建 + 签名 + 收产物到 `devices/nubia/cerro/prebuilts/aurora-apps/`
- [ ] 与 ROM 内置"留声机"（Gramophone）的替代关系：预装 Aurora Music 后移除/停用 stock Gramophone
- [ ] 上游字符串里的散落 "PixelPlayerOSS" 文案（设置内多处）统一替换
