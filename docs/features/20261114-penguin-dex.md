# PenguinDex 外屏桌面

已接入源码，待统一构建和真机验收。

- 采用 PenguinDex revision `2b6f45ddd8213306bc38fd312c3c92e22d5d7725` 的触控板、桌面控制面板与 Dock。uwu 提供外接桌面模式、连接状态、原生桌面窗口和镜像设置。Launcher3 复用 Penguin Launchpad 的搜索与分页界面，应用数据走 Launcher3 的 AppsStore；Launchpad 关闭后恢复原生应用列表入口。
- 打开外接桌面后，通知提供手机触控板入口及外屏控制区按钮。当前通知选择第一个符合资格的显示器，触控板始终绑定该通知选定的显示器。外屏状态栏右侧的点击也可打开控制面板，保留原有下拉手势。外接桌面页可分别关闭触控板、启动台和控制面板。仅前台已解锁用户的可信、支持承载任务的非镜像显示器可以启动。
- 外接桌面自动连接分支使用扩展模式，尊重已保存的镜像选择；退出自动桌面时恢复先前的镜像设置。断开或切换模式后清理外屏面板和虚拟鼠标。触控板离开前台后关闭，创建失败显示提示。Dock 复用 Penguin 的圆角和玻璃风格，可降级到不透明度更高的颜色。
- 重放使用 `settings-ext.patch`、`launcher3.patch` 和 `frameworks-base.patch`。`uwuSettingsExt` 随产品安装 `PenguinDex`，另构建 `Launcher3QuickStep` 和 `SystemUI`。验收覆盖外屏热插拔、镜像切换、不同用户、多个屏幕、锁屏、触控板点击和拖拽、外接键鼠及 Dock 交互。[移植说明](../../patches/uwu/first-five/README.md)

## PenguinAOSP 对照

远端工作区根 HEAD 为 `0df75b920a574cc89f7eac30599c90cb4498c7c7`，DEX 资料仍有未跟踪文件。核对 `Launchpad.kt` 和 `DexLaunchpadView.java` 的 SHA-256 与本地已锁定的 PenguinOS 上游副本一致，从本地副本移植。移除了对共享 overlay flags 的整值保存与还原，修正原 Python 接线绕开当前 AppsStore、外屏状态栏拦截整段手势、关闭时 Escape 进入缺失应用列表等问题。另修正 uwu 自动桌面连接误启镜像的问题；在支持内容模式切换的屏幕上，镜像会关闭任务承载。启动台只枚举当前用户可启动且未锁定的应用，其他资料仍可通过原生应用列表管理。

远端 FT17 记录了 APK 安装，外屏行为仍无实测结果。Aurora 设备验收独立记录。
