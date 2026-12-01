# uwuAOSP / Neoteric 隐藏对照与按应用 Custom ROM Hide 方案

> **已退役 (2026-11-22)。** 由 [Neoteric HideDeveloperStatus](20261122-neoteric-hide-developer-status.md) 取代；勿再 apply `patches/uwu/custom-rom-hide`。对照见 [20261122 对照](20261122-uwu-neoteric-aospa-hide-compare.md)。


日期：2026-11-15，步骤 2 源码接入同日完成。状态：**步骤 2 源码已接入（隐藏执行仍为空操作）；未编译、未刷写、未做真机行为验证。不得视为隐藏已完成或支付宝已通过。**

第 2 步已按本方案写入可重放补丁 `patches/uwu/custom-rom-hide/`，接入独立启用名单、选择器、策略组件和启动链传递；libc 只设门控、不改写内容。Keybox / Keystore 未被修改。新版基线与工作边界见 [重建设计](../AURORA-REBUILD.md) 和 [AGENTS.md](../../AGENTS.md)。

## 1. 本轮需求与判断依据

用户明确的前提：

- 旧 AuroraAOSP 的环境能力参考 Neoteric OS，用户反馈当时支付宝可以正常使用。这是需要保留的体验回归依据。
- Keybox 相关能力已由用户确认没有造成设备不安全提示；本轮保留当前 uwu 的 Keybox / 证明处理实现，不更换为旧实现。
- Custom ROM Hide 对部分银行应用有必要，但会给某些游戏带来封号风险。因此不能全局开启，也不能用“叠加更多隐藏”作为方案。
- 参考 uwu 的 Keybox / Tricky Store 应用选择体验，提供独立的 Custom ROM Hide 应用名单。
- 先核对和规划，实施另行推进。本篇中的设置名、源码路径和策略均为拟定方案，不能视为已经实现。

对“旧版支付宝可用”的解释：保留用户实测结论，但不能据此认定每一项旧过滤都必要，也不能认定通过由 libc 隐藏单独造成。当时的设备、ROM、支付宝版本、Keybox、调试状态和服务端判断可能共同影响结果，后续用相同条件逐项回归。

## 2. 核对范围与来源限制

### 2.1 当前实际编译树

- `source/frameworks/base`：`cf335ab632a888c61aca08111e61cd58daefee59`。
- `source/packages/apps/uwuSettingsExt`：`496861010cf4bcd7e3f7cb9dbbe46db6807cae7f`。
- `source/bionic`：`ff3bb041547924ac1a7504e4b3bd3ea18169ca2f`。
- 仓库已有其他能力的未提交修改；上述 revision 是基线定位，不代表工作区整体干净。
- 已核对当前 `PropImitationHooks.java`、`util/custom/KeyboxImitationHooks.java` 与各自基线 HEAD 一致；不能把上游已有能力算作 Aurora 的隐藏迁移成果。

### 2.2 Neoteric 对照可用到什么程度

历史 [同类 ROM 调研](20261003-romhide-peers-sunos-neotric-pixelos.md) 对照的是 `Neoteric-OS/android_frameworks_base` 的 **bka** 分支。仓库保存的 [BKA 移植代码](../../vendor/auroraos/bka-hide/) 可以检查当时移植后的实现，但它不是带有完整上游 revision 证明的 Neoteric 原始源码快照。

本轮再次请求该组织的 frameworks/base、bionic、Settings 仓库 API，以及 bka 的两个原始 Java 文件，均返回 HTTP 404。公开仓库检索也未取得可核对的对应来源。404 只说明本次匿名访问不可用，不能断言项目已删除、停更或功能已移除。因此本篇使用“Neoteric 历史 bka 对照”，不宣称已经完成其最新发布版源码审计。

`neo-reference/` 当前主要是镜像存档，README 中的旧源码目录说明不能作为源码仍在的证据；本轮没有解包或运行旧镜像来验证功能。

### 2.3 不混淆两个 uwu 检出

[uwu 参考镜像的 RomHidePolicy](../../reference/feature-mirrors/uwuaosp/frameworks/base/services/core/java/org/uwuaosp/romhide/RomHidePolicy.java) 位于另一个检出，HEAD 为 `050cc7d3089ee40ff98445f86c0e4b80f4038569`。它按 `org.lineageos.` / `lineageos.` 前缀过滤包可见性，是 PackageManager 策略，**不是 libc Custom ROM Hide**，当前实际编译树也没有该策略文件。不能将它算作当前已接入能力，或顺便复制为全局隐藏。

## 3. 对照结果：保留、补齐和避免重复的部分

### 3.1 Keybox / 证明：保留当前 uwu 实现

当前 uwu 已有三层相关接入：

- [uwuSettingsExt 证明设置页](../../source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/attestation/KeyAttestationSettingsActivity.kt)：导入和清除 Keybox、PIF，以及 Keybox 应用排除列表。
- [AttestationService](../../source/frameworks/base/services/core/java/com/android/server/custom/AttestationService.java)：`shouldUseKeybox(targetUid)` 按目标用户读取名单，再通过 PackageManager 映射目标 UID 的包。共享 UID 中只要有一个包在排除名单，就不使用 Keybox。
- [Keystore2](../../source/system/security/keystore2/src/security_level.rs)：通过证明服务查询是否使用 Keybox；服务不可用或查询失败时返回不使用。不能把这一层与应用进程中的 Java hook 混为一处。

Neoteric 历史 bka 移植副本的 [KeyboxImitationHooks](../../vendor/auroraos/bka-hide/frameworks/plasmaos/KeyboxImitationHooks.java) 主要处理已有证明叶子证书和替换证书链；当前 uwu 还包含生成证明材料及服务端策略，不宜整份回退覆盖。

**决策：沿用用户已确认的 Keybox 能力、配置和排除名单。Custom ROM Hide 不读写 Keybox、PIF，也不改变证明策略。**

### 3.2 属性伪装：保留现状作为对照，不加游戏表

当前 [PropImitationHooks](../../source/frameworks/base/core/java/com/android/internal/util/PropImitationHooks.java) 包含 GMS unstable / Play 商店 PIF、ARCore stock fingerprint、Photos Pixel 属性和 Netflix 可配置机型等分支；`persist.sys.pihooks.disable.gms_props` 只控制相应 GMS 属性分支，不能当作所有隐藏的总开关。清除导入 PIF 会退回获取值或资源默认值，也不等于关闭伪装。

Neoteric 历史调研与 [旧移植副本](../../vendor/auroraos/bka-hide/frameworks/PropImitationHooks.java) 还包含多组硬编码游戏机型。它们属于机型适配/属性修改，不能因来源是 Neoteric 就一起移植。

**决策：本轮不追加游戏机型表、不把属性伪装与 Custom ROM Hide 名单联动。Photos 等已有上游能力另按明确产品需求处理，不把删除它们作为本方案的前置条件。**

### 3.3 隐藏开发者状态：有实际需求时单独按应用补齐

Neoteric 历史 bka 的 [HideDeveloperStatusUtils 移植副本](../../vendor/auroraos/bka-hide/frameworks/plasmaos/HideDeveloperStatusUtils.java) 用包名集合控制三项设置：`adb_enabled`、`adb_wifi_enabled`、`development_settings_enabled`。

当前 uwu 编译树未找到 `HIDE_DEVELOPER_STATUS`、对应工具或按应用的挂钩；旧全局 SettingsProvider spoof-dev 注入也未发现。

**决策：Custom ROM Hide 勾选不自动隐藏调试状态。银行应用如果只因调试设置失败，优先验证单独按应用隐藏这三项是否足够，再决定是否需要 libc 处理。** 如实施这一补齐项，需检查 `getInt` 的带默认值/不带默认值入口、字符串读取、缓存和用户切换；不能照搬旧脚本只补部分 `getInt` 就宣称覆盖。

### 3.4 隐藏应用列表：不能与环境隐藏合并

历史 bka 调研记录有 `HideAppList`，对指定观察者调整包可见性；它与“选择哪些应用接受环境隐藏”含义不同。

当前实际树未找到历史 `HIDE_APPLIST`、`HideAppListUtils` / `HideAppListCache` 接入。与另一份 uwu 参考镜像的全局包前缀过滤也不是同一个机制。

**决策：不为完成 Custom ROM Hide 自动增加一套应用列表过滤。** 如果实测是包可见性导致银行失败，再另行做最小范围方案，并保留正常 Intent、组件解析、支付跳转和无障碍行为。

### 3.5 libc Custom ROM Hide：必须从全局排除改为显式启用

当前编译树 bionic 未找到旧 `custom_rom_hide` 文件、构建项或 hook 引用。历史 Neoteric 调研记录同样未见这套 libc 实现；不能由此声称 Neoteric 所有发布版均没有其他闭源或未公开机制。

旧 Aurora 保存的实现按普通应用 UID 范围判定，除极少数豁免外普遍介入。它包含路径/目录过滤、proc 文件替换、挂载过滤与改写、属性过滤、cmdline 改写、sepolicy / VINTF 内容过滤，以及 stat/readlink/fd 处理。

**决策：新版需要的是“只对选中应用启用的 Custom ROM Hide”，而不是“全局开启后把游戏逐个排除”。** 不再用旧 `ROM_HIDE_EXCLUDE_APPLIST` 的语义；旧排除名单也不能自动迁移成新启用名单。

## 4. 旧实现里应删减或重新论证的内容

[旧 Aurora libc 源文件](../../vendor/auroraos/bionic/custom_rom_hide.cpp) 和 [旧 Plasma 源文件](../../vendor/plasmaos/bionic/custom_rom_hide.cpp) 不是相同版本。Aurora 副本只见内置进程豁免，没有 Plasma 副本中的运行时排除文件读取；旧 Java 工具却会写 `/data/misc/rom_hide/exclude.list`。因此不能只看到设置页或文件存在，就认定两者已经接通。

具体处理原则：

- **删除硬编码 dm 伪装。** 旧代码有 `DM_MAJOR=253`、分区 minor 0…4 和挂载路径改写；与历史 cerro 官机基线不符，也不适合多机型。新版不复制这些映射，也不用关闭开关掩盖残留。
- **删除固定 inode 伪装。** 例如 `/data/local/tmp` 的 `st_ino=4223` 没有通用设备依据，不纳入新版。
- **不默认重写 build 身份。** `ro.build.type=user`、`ro.build.tags=release-keys`、`ro.debuggable=0` 等可与真实构建、Java Build、其他读取途径不一致。保持真实产品配置；不靠 libc 将 userdebug 伪装成 user。
- **不默认加入 boot/cmdline 锁定态改写。** 与 Keybox 分开，不能因为旧实现有 orange/unlocked 替换就自动保留。
- **ROM 特有路径/属性过滤是首批候选，仍需证据。** 从旧代码提取明确的 ROM 痕迹规则，逐项证明对目标应用有帮助，并检查属性 get/find/枚举和路径查询是否一致；不重新复制与当前 uwu 无关的旧 ROM 关键词。
- **mounts / mountinfo 的删除规则先单独评估。** 不改设备号、不随意将 rw 改为 ro；不能因出现 overlay 就认定异常或全部删行。对已选银行应用确实有必要的规则，需与 stat、readlink、fd 视图一起验收。
- **sepolicy 二进制、VINTF 过滤和 memfd 替换不进入首批默认集合。** 这些是旧机制中需要验证一致性的高复杂度部分；没有银行场景增益和成组一致性证据，不纳入交付配置。
- **未选应用不得经过这些内容修改。** 所有旧入口，包括属性、open/openat、目录枚举、stat/statx、fd/readlink 等，必须使用同一个进程策略门控，不能只在其中一两个入口加名单判断。

这是删减式移植。Custom ROM Hide 名称保留，具体启用哪些过滤由最小必要规则和实测决定；“所有旧隐藏都开”不作为银行兼容配置。

## 5. 应用名单与设置体验

### 5.1 名单语义

拟在 uwu 的 Spoofing Settings 页面增加 **Custom ROM Hide → 启用的应用**：

- 默认空名单；勾选应用才启用环境隐藏，未勾选保持现有 uwu 环境。
- 不预选支付宝、银行或游戏，不按应用名称、分类或包名前缀自动猜测。
- 页面说明：“仅对所选应用隐藏部分自定义 ROM 环境信息。部分游戏可能不兼容；更改后需重新启动相关应用。”
- 页面显示已选数量，支持搜索名称/包名、逐项勾选、取消和清空。复用当前组件的加载、错误和重试状态。
- 空名单即关闭，不另加一个容易造成状态歧义的用户总开关。构建层的移除/回滚另有明确流程。
- 与当前 **Keybox 排除应用** 并列；明确写出“勾选启用”和“勾选排除”的差别。两套名单互不复制、互不覆盖，Keybox 状态不因 Custom ROM Hide 改变。

### 5.2 复用现有应用选择器

参考 [AppSelectionActivity](../../source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/apppicker/AppSelectionActivity.kt) 和 [KeyAttestationSecureSettings](../../source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/attestation/KeyAttestationSecureSettings.java)：

- 增加独立 mode，拟名 `custom_rom_hide_inclusion`，不要把 `keybox_exclusion` 改成兼任多个用途的模式。
- 抽出“多选”“加载已安装应用”“加载/保存名单”的模式行为；当前代码将这些行为直接绑定到 Keybox mode，不能只加一个常量就认为已支持新页面。
- 复用名称、图标、包名排序和搜索；默认不提供“全部开启”的快捷操作，避免误选全部游戏。
- 不照搬 Tricky Store 中 AUTO / LEAF_HACK / CERT_GEN / SKIP 的证明模式后缀。这些模式对 libc 环境过滤没有相同含义。
- 本仓库已下载的 Shinkai Tricky Store 页面和服务仅作为名单交互对照，不是当前 uwu 的运行实现，也不移植其默认 target list。
- 配置存入每用户 Secure 设置，拟名 `aurora_custom_rom_hide_packages`，以规范化包名集合为内容。可沿用当前名单的冒号分隔、去重和稳定排序；不能复用 `keybox_excluded_packages` 键。
- app picker 不应因加载失败而写空名单；显示失败并保留原值。搜索过滤也不能删除未显示项目。包更新期间保留选择，确认卸载后再按策略清理。

## 6. 策略执行与 libc 接入方案

### 6.1 一份权威配置，系统负责身份解析

设置页只保存用户选择。system_server 中拟新增独立策略组件，读取目标用户的名单，用 PackageManager 解析包、完整 UID、进程归属和用户状态，维护不可变快照；监听设置变更、用户/资料生命周期、包增删改。

不在 libc 的每次 open/property 查询里调用 Binder、Settings 或 PackageManager；不让所有应用读取全设备银行应用名单；也不把原来的 `/data/misc/rom_hide/exclude.list` 改名后继续作为全局共享文本真相源。

拟以 `(userId, packageName)` 表示选择，再由系统解析到具体启动实例。不能仅使用 appId，避免主用户、工作资料与应用分身串用策略；卸载后 UID 复用不能继承旧进程的隐藏状态。

### 6.2 进程启用必须早于应用代码执行

首选方向：在应用启动链由可信系统策略计算 enable/disable，随 Zygote 专门化传给子进程，在加载应用代码/JNI 前初始化私有 libc 策略状态。libc 默认关闭，只有明确且有效的应用启动授权才能打开。

实施前需逐条核对 `ProcessList` / `ZygoteProcess`、`ZygoteArguments`、`ZygoteConnection`、`Zygote` 和 JNI 专门化路径，选择现有基线可用的参数或受控 FD 传递方式。不要未经核对就占用 runtimeFlags 位或新增外部可调用 ABI；新增协议要同步校验参数来源、权限与生命周期。

必须覆盖并测试普通 fork、USAP 专门化、app zygote、32/64 位及已有子进程路径。zygote/system_server 自身始终关闭；不得在 zygote 预加载阶段把某个应用的开关或伪装后的数据缓存给后续所有进程。

初版不采用 `/proc/self/cmdline` 截冒号来推断包名：Android 进程可有独立名称，native 子进程也不一定以包名命名。原始进程名只能辅助诊断，不能代替系统确认的身份。

### 6.3 共享 UID、隔离进程和失败策略

- **共享 UID / 共享进程：** 不能保证按包隔离时不启用部分成员。候选策略为所有相关成员明确选中才允许启用；否则显示冲突并维持关闭。不能套用 Keybox 的“任一命中”逻辑直接打开隐藏。
- **隔离进程、WebView / SDK sandbox：** 首批不按 UID 猜测归属、不继承到其他应用共用服务；无法证明所属目标时保持原始行为。银行校验若在这些进程中执行，列为覆盖边界和后续独立验证项，不能悄悄标记全包覆盖。
- **native fork/exec 子进程：** 审查状态继承和 exec 后重新初始化规则；身份不明或 exec 后授权丢失即回到关闭，不写成所有后代天然受覆盖。
- **系统、shell、安装器等公共进程：** 不因服务了某个已选应用而开启环境隐藏。
- 配置不可读、设备未解锁、解析失败、找不到包、策略服务未就绪、传递失败、版本不匹配时，均保持原始环境，并给出有限的系统诊断信息；不得退回“所有普通 UID 默认隐藏”。
- 设置写入成功与策略生效分开表示。已运行进程可能已经缓存属性或持有替换 fd，因此新增/取消后以重新启动目标应用为明确生效边界，不宣称热切换能立即恢复所有视图。不为更新一项名单终止无关应用或所有游戏。

### 6.4 旧代码迁入方式

从当前 uwu bionic 精确修改需要的调用点，提取经批准的最小过滤逻辑，逐个列出 open/openat、目录、property、stat/readlink/fd 等覆盖范围。不能仅复制一个 `.cpp`：当前基线没有旧 hook/header/build 接入，复制后既不能证明有作用，也不能证明无副作用。

framework 负责统一决策，libc 负责执行，设置负责展示；公共能力不写死 cerro、nubia 或官机分区布局。新增符号与构建项遵守 bionic ABI/namespace 约束，必要时只用平台私有接口。

## 7. 可重放、关闭与恢复

旧 [BKA 集成脚本](../../vendor/auroraos/bka-hide/patches/integrate_bka_hide.py) 依赖当前 uwu 缺少的 `HIDE_APPLIST` 锚点，且复制工具包的路径与导入命名不一致；它会先写入再检查后续锚点，不作为本方案入口。旧 `apply-all.sh` 受 Voltage 基线保护，也不用于新版隐藏迁移。

新版单独形成 `patches/uwu/` 补丁集合及 apply/check/reverse 入口，明确绑定 framework、bionic、uwuSettingsExt 的基线。先检查所有依赖、上下文和文件冲突，再写入；上下文不匹配时明确失败。重复 apply 无新变化，reverse 撤销相关源码、构建项和接线，不能仅安装 no-op stub 或改 toggle。

开关关闭分两种验收：

1. **用户取消勾选/清空：** 重新启动相关应用后，所有 Custom ROM Hide 入口恢复原始路径；不修改 Keybox 名单或导入数据。
2. **构建移除功能：** 从干净 uwu 基线可重放，也能完整 reverse；不残留 hook、调用不存在类的 UI、构建项、init/SELinux 配置或运行时名单文件。保留并说明配置数据处理，不未经授权清用户数据。

## 8. 实施次序与每一步的完成条件

1. **固定最小回归集。** 记录目标设备、ROM/build 类型、银行/支付宝版本、已知存在问题的游戏及其包名、当前 Keybox/PIF 与调试状态；保留用户旧版可用经验。结果按机型和版本记录，不把旧版结果挪用为新版已通过。
2. **先做名单与策略闭环，隐藏执行保持空操作。**（源码已接入，2026-11-15。）已完成独立设置键、选择器 mode、用户隔离和进程身份传递；主机测试覆盖名单解析、用户隔离、共享 UID 冲突保持关闭、失败关闭、选择 A 不影响 B。libc 执行仍为空操作，明确尚未实现内容过滤。未跑 Android 模块构建，未在设备上验证启动链。详见下方“步骤 2 源码接入记录”。
3. **按最小集合加入过滤。** 先测按应用开发者状态是否能解决特定失败，再对确需 Custom ROM Hide 的目标加入有依据的 ROM 痕迹过滤。保持 Keybox 不变；每次只改变一类过滤，记录增益和回退。需要 mounts 等复杂处理时另列证据与一致性验收。
4. **完成相关构建与故障验证。** 编译 framework、SettingsProvider（若涉及）、uwuSettingsExt、bionic 及实际消费者，并跑针对策略、启动链和 native 入口的测试。构建按 AGENTS.md 用受限资源的独立后台进程运行，记录日志和退出码；不在工具会话中持有长构建。
5. **真机对照与清理后交付。** 验收开/关/失败/恢复，固定实际交付的过滤集合；更新本篇与排障记录，交付时区分源码接入、构建通过和逐机型行为结果。

## 9. 验收场景与判定

### 9.1 银行 / 支付宝

同一台设备、同一应用版本、相同 Keybox/PIF、相同网络/调试条件下，记录：现有 uwu → 仅按应用开发者状态（若实施）→ 仅 Custom ROM Hide → 确有必要的组合 → 取消并重启恢复。不能把 Keybox 切换、服务端偶发成功或清除应用数据后的变化当作环境过滤成功证据。

由用户在测试设备上验收相关入口、登录/认证、安全提示和正常支付流程；保存必要现象、错误码与脱敏日志，不记录密码或支付凭证。不能仅用检测器分数替代业务场景，也不能承诺服务端永久接受。

### 9.2 游戏与未选应用

- 默认空名单时，与当前 uwu 相比没有新增环境内容改写。
- 给银行 A 勾选后，未选游戏 B 的属性、mounts、文件查询和进程状态均不随 A 的设置变化。
- 验证游戏 B 在 A 前后启动、A 取消后启动、多用户切换、重启、USAP 复用等顺序，排除 zygote 状态泄漏。
- 使用用户指定的测试条件观察兼容性，不通过大量重复触发反作弊来“证明不会封号”。验收结论限于实际设备、应用版本和测试范围。

### 9.3 稳定性、身份和恢复

- 主用户/工作资料/应用分身名单独立；共享 UID 冲突按设计可见且保持关闭。
- app 更新保留选择；卸载重装及 UID 复用按确定规则处理，不能把旧 UID 授权给其他包。
- 名单缺失、损坏、锁定、服务失败、参数拒绝等场景不扩大作用范围，不导致应用启动失败。
- 检查 `getprop`/native property API、Java API、stat/statx/fstat、readlink、fd 复制/关闭、目录枚举以及 proc 不同入口的一致性；未实现途径在记录中明确列出。
- 选择变更并重启后完整恢复，验证不影响已确认的 Keybox 与 PIF 行为。native 调用和直接 syscall 的覆盖边界必须如实记录。
- 刷写前核对设备与产物兼容性、阅读 [排障记录](../TROUBLESHOOTING.md)，不热推 Settings.apk。

## 10. 本轮结论与待补证据

确定的实施方向：**保留 uwu Keybox；复用当前应用选择器的交互；新增独立、默认空的 Custom ROM Hide 启用名单；系统确认目标身份后按进程执行；删减旧过滤，不全局叠加。**

仍需在实施前/实施中补齐：

- 可访问且能定位 revision 的 Neoteric 原始源码或发布版对应源码；目前只能完成历史 bka 对照，不能声称最新上游完全一致。
- 用户旧版支付宝通过时的精确构建、应用和配置，以及需要覆盖的银行与游戏版本；不阻止先做可重放的名单/策略实现，但影响过滤规则验收。
- 当前 uwu 启动协议中最合适的安全传递点，以及普通 fork、USAP、app zygote 与 isolated/SDK sandbox 的实际覆盖证据。
- 首批银行场景真正需要的过滤集合；源码存在某条规则不是保留理由，用户反馈的游戏风险也不能靠空名单以外的全局隐藏来回避。

本轮步骤 2 已修改功能源码并形成可重放补丁，但未编译、未刷写、未做真机行为验证。不得将本篇状态改成“隐藏已完成”或“支付宝已通过”。

## 11. 步骤 2 源码接入记录（2026-11-15）

接入入口：`patches/uwu/custom-rom-hide/`，`scripts/apply-uwu-custom-rom-hide.py`，`scripts/test-uwu-custom-rom-hide-replay.py`，`scripts/test-uwu-custom-rom-hide-policy.py`。基线仍为 `frameworks/base` `cf335ab632a888c61aca08111e61cd58daefee59`、`bionic` `ff3bb041547924ac1a7504e4b3bd3ea18169ca2f`、`packages/apps/uwuSettingsExt` `496861010cf4bcd7e3f7cb9dbbe46db6807cae7f`。工作区上已有的 first-five、app-backup、proxy-network 补丁保持 applied；`SystemServer.java` 接线插在 `AttestationService` 之后、其 `if` 块结束之前，避免与 app-backup 的 `AppDataBackupService` 上下文冲突。未提交、未推送。

### 已实现

- 设置键 `aurora_custom_rom_hide_packages`（`Settings.Secure.AURORA_CUSTOM_ROM_HIDE_PACKAGES`），每用户、冒号分隔、去重、稳定排序。默认空名单即关闭，无额外用户总开关。不复用、不改写 `keybox_excluded_packages`。
- Spoofing Settings 新增 “Custom ROM Hide → 启用的应用”，与 Keybox 排除名单并列，文案区分“勾选启用”和“勾选排除”。
- `AppSelectionActivity` 新增独立 mode `custom_rom_hide_inclusion`；抽出多选、加载已安装应用、加载/保存名单。复用名称/图标/排序/搜索；无“全部开启”。加载失败不写空名单；搜索不删除隐藏项。确认卸载（非更新）后由策略服务清理该包，更新保留选择。
- `CustomRomHidePolicyService` 读取每用户名单，经 PackageManager 解析包与 UID，维护不可变快照，监听设置、用户/资料生命周期和包增删改。通过 `LocalServices` 的 `CustomRomHideInternal` 向启动链提供判定，不向应用发布 Binder，不让应用读取全机名单。
- 身份以 `(userId, packageName)` 表示。共享 UID 仅在全部相关成员都被明确选中时启用，否则选择器显示冲突并保持关闭。隔离进程、SDK sandbox、WebView zygote、system/shell/installer、子 zygote 以及无法证明的身份均关闭。失败（不可读、解析失败、服务未就绪、UID 解析失败等）关闭，不回退为“普通 UID 默认隐藏”。
- 启用在应用代码/JNI 加载前完成：`ProcessList` 在普通 Zygote、app zygote 子进程和 WebView 启动点计算开关；经已有 `zygoteArgs` 传递 `--aurora-custom-rom-hide`。`ZygoteProcess` 在 `processClass` 之前将其作为 Zygote 参数解析。`Zygote.childMain`（覆盖 USAP 专门化）和 `ZygoteConnection.handleChildProc`（普通 fork 与 app zygote 连接）在专门化之后初始化私有 libc 状态。未占用 `runtimeFlags` 位，未改 Keybox/PIF。

### Zygote / USAP / app zygote 覆盖与证据边界

- 代码路径覆盖：普通 `Process.start`、`AppZygote.startProcess`、`Process.startWebView`（后者策略恒为关闭）。USAP 走 `Zygote.childMain`；非 USAP 与 app zygote 子进程走 `ZygoteConnection.handleChildProc`。32/64 位共用同一套 Java/JNI/libc 代码。
- 证据限制：以上为源码路径核对，不是设备上的 fork/USAP 复用/多用户切换实测。未跑 Android 构建，因此 JNI 链接 `aurora_custom_rom_hide_set_authorized`、sepolicy 无需新域（仅 LocalService）等只能在后续构建中确认。
- `invoke-with` 包装进程在 exec 后新镜像默认关闭，不宣称覆盖。

### 已设门控、尚未挂钩的 native 入口

已挂钩但步骤 2 不改写内容（`aurora_custom_rom_hide_should_rewrite()` 恒为 false）：`open` / `__open_2` / `openat` / `__openat_2`（`creat` 走 `open`），`stat` / `lstat` / `readlink` 包装，`opendir` / `fdopendir` / `readdir`，`__system_property_get` / `find` / `find_nth` / `read` / `read_callback` / `foreach`。

尚未挂钩：SYSCALLS.TXT 生成的 `fstat` / `fstatat` / `statx` / `readlinkat` 及直接 syscall，`close` / `dup` / `dup2` / `dup3` / fdsan，`getdents64` 原始入口，`fstatfs` / `statfs`，以及 Java `SystemProperties` / `Build` 等更高层 API。步骤 3 若加入过滤，这些路径必须一并论证一致性。

native fork-without-exec 会继承当前进程内存中的授权；exec 后新镜像默认关闭。不在 zygote 预加载中缓存开关。

### 步骤 3/4/5 仍待完成

- 步骤 3：按最小集合加入有依据的内容过滤；先评估按应用开发者状态是否足够；保持 Keybox 不变。
- 步骤 4：构建 framework、uwuSettingsExt、bionic 及消费者，并做策略/启动链/native 入口测试。本轮明确未启动 `scripts/start-uwu-build.py` 或其它长模块编译。
- 步骤 5：真机对照银行/支付宝/未选游戏、开关恢复与 Keybox/PIF 互不干扰，再固定交付过滤集合。

