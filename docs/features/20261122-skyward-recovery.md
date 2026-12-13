# AuroraLynx Recovery

Skyward 源码来自 [kirklin/skyward](https://github.com/kirklin/skyward)，版本由 [UPSTREAM_REVISION](../../vendor/auroraos/skyward-devices/UPSTREAM_REVISION) 固定。集成以设备已经能构建 AOSP recovery 为前提。

界面实现、验收与发布仓库记录见 [AuroraLynx Material 3 Expressive](20261123-auroralynx-md3e.md)。

## 构建

在能构建原生 recovery 的 Android 源码树中，使用设备原有的 lunch 产品和镜像目标。

```bash
scripts/build-aurora-skyward.sh /path/to/aosp <lunch-product> recoveryimage
```

独立 recovery 使用 `recoveryimage`。设备把 recovery 放在 boot 或 vendor_boot 时，选择 `bootimage` 或 `vendorbootimage`。生成完整 OTA 使用 `otapackage`。Aurora 的 uwuAOSP 入口也可以继续用 `python3 scripts/start-uwu-build.py --skyward --product <lunch-product> --bounded --jobs 4 recoveryimage`。

脚本根据 lunch 获取目标 ABI 和设备名，默认从 Android recovery 的 `prop.default` 生成配置。原产品仍需提供匹配的内核、设备树、厂商文件、固件和正常工作的 recovery 构建。这套 Android 补丁基于当前 AuroraAOSP 使用的 Android 17 构建规则，若基线有变化，补丁在上下文不匹配时会报错。排障实验可显式设置 `AURORA_SKYWARD_DEVICE_OVERRIDE=1` 使用仓库中的设备配置。

Skyward staging 生成的是独立 ramdisk。AOSP init 在 recovery 中看到 Skyward 标记后默认进入 SELinux Permissive。关闭 [构建开关](../aurora-patch-toggles.md) 并重建对应镜像即可恢复原 AOSP recovery。正常 Android 引导沿用自己的 SELinux 配置。

## 数据和设备服务

- `/data` 通过 bootconfig 和硬件属性查找 Android 的 fstab，再检查 recovery fstab。沿用 Skyward 的 KeyMint、metadata 映射和用户 FBE 解锁实现。构建把对应 Android 产品的 `libvndksupport.so` 及 bootstrap `libdl_android.so` 纳入 staging，补齐在旧诊断镜像中发现的依赖缺口。
- 构建从 Android Make 的已安装文件列表提取内核模块加载清单。早期驱动继续由 Android ramdisk 加载。Skyward 在挂载当前槽后从只读分区加载其余驱动，复用 Android 的 `modprobe`、依赖关系和 blocklist。按设备 fstab 挂载 vendor、odm 下存在挂载点的只读独立分区，为驱动提供固件和 DSP 文件。构建也会在 recovery 中预载产品的 ueventd 规则，让设备节点权限和固件搜索路径在 vendor 挂载前就能注册。
- WLAN 从 Android 产品声明的 `wpa_supplicant` 和 BoardConfig 的驱动路径、控制节点及开启值生成配置。构建也会从随产品安装的 init rc 导入 WLAN 的 post-fs-data 校准信号。需要校准的设备等待 /data 和无线接口就绪后，再沿用 Android HAL 的带 NUL 驱动状态写入方式。Skyward 沿用自己的联网界面。依赖专有驱动初始化或定制 supplicant 启动参数的产品需要逐机验证。
- 移动网络从同一套产品 `modules.load` 和 Make 已安装文件里的调制解调器助手（`rmt_storage`、`netmgrd`、`qcrild`/`rild` 等）生成 `[mobile]`。没有这些产物的产品不出现该页。运行时执行 vendor/odm 上已有的助手，等待 `rmnet_data`/`ccmni`/`wwan` 接口，DHCP 或沿用已有 IPv4。不选择 APN。详见 [AuroraLynx 移动网络](20261124-auroralynx-mobile.md)。
- 振动优先使用内核声明的 evdev `FF_CONSTANT`，其他设备可使用 `FF_RUMBLE`。evdev 可能将 rumble 映射成正弦波形，而部分驱动拒绝这种波形。驱动初始化或播放失败时，recovery 仍能使用。
- 声音接入 Android 的内核模块和 TinyALSA，支持枚举 PCM、查询 mixer，以及用 `tinyplay <wav> -D <card> -d <device>` 验证已路由的播放设备。厂商 Android Audio HAL、DSP 与扬声器自动路由尚未接通。

真机验收需分别记录 `getenforce`、metadata 解密与 `/data` 挂载、使用原有凭据的用户 FBE 解锁、振动开关、WLAN 扫描/连接/关闭以及实际音频输出。通用硬件启动与密钥发现接在 Skyward 的 A/B 槽挂载流程上。A-only 设备尚未接入这一运行时流程。以下 Cerro 记录来自先前诊断镜像。

## 构建验证

2026-11-23 使用默认通用配置为 `uwu_cerro-cp2a-userdebug` 构建 Android 17.0.182 的 `recovery.img`，退出码为 0。解包核对了 init 标记、两份 DLKM 加载清单、ueventd 规则、KeyMint 链接依赖及 TinyALSA 工具，并验证了 AVB 签名。arm64 和 x86_64 的独立 overlay 构建及 69 项宿主检查通过。随后按授权在 Cerro B 槽刷入 17.0.182 recovery。原系统为 17.0.181，刷写对象为 `recovery_b`。

## Cerro 实测

- 2026-11-23 通用版已真实重启进入新版，机上 recovery 二进制 SHA-256 与构建产物一致，`getenforce` 返回 `Permissive`。Skyward 自动发现厂商服务并完成共享密钥协商，`/dev/block/dm-7` 以 f2fs 挂载到 `/data`，日志记录仍锁定的用户列表为空。ADB root 实测可读取用户 0 的 CE 和共享存储目录属性。本次未验证带锁屏凭据的输入流程。

- Cerro B 槽针对设备上正在运行的 uwuAOSP 17.0.181 单独制作验证镜像。Skyward 0.5.1 在 Enforcing 下进入首页，现场已确认显示。该镜像用构建属性生成 TOML。独立调整了日志读取权限，以定位测试故障。
- 上一轮实测通过 Skyward 启动 AOSP fastbootd，并成功刷回原 AOSP recovery，Android 启动正常。刷入后需真正重新引导，见 [排障记录](../TROUBLESHOOTING.md)。
- 文件传输可以打开。关掉时界面无响应：AOSP configfs 在 `UDC none` 写完后才把 `sys.usb.state` 设为 `none`，而 MTP 线程要等这个属性才退出，写操作又要等端点关闭。关闭路径改为先停 MTP 服务并关掉 functionfs，再切回 adb。Cerro 上开关后 adb 仍在。
- 文件传输开着、无人操作时 adb 仍会自己掉一下再连上。息屏时不关显示控制器的改动没有消掉这个现象，已从补丁里拿掉，没有进 git。
  新版在 USB 枚举、恢复链路期间阻止系统休眠。读取 UDC 状态失败且 USB 配置仍启用时也暂缓休眠。显示关闭流程照常运行。Cerro B 槽测试镜像已核对二进制哈希，ADB 在启动后至少 232 秒仍是同一 transport。事件监测期间无断开，跨过默认 120 秒息屏阈值。本轮未直接观测屏幕或验证文件传输。
- Cerro 的 userdata 使用 metadata 加密和 f2fs。当前诊断镜像能挂载 `/metadata`，`qseecomd` 启动后反复 SIGSEGV，TEE listener 未就绪，`/data` 未挂载。已撤销给 vendor socket 默认调用 `listen()` 的实验，AOSP init 仅在配置带 `+listen` 时调用。vendor 库顺序调整仍是实验，尚未证明能修复崩溃。 在保留原 AOSP 策略的 Cerro B 槽诊断镜像中，首次失败发生在服务发现阶段：`/vendor/bin/init.qti.qcv.sh` 返回 `EACCES`。该脚本用于确定 vendor manifest SKU。此前的 qseecomd 崩溃来自放宽过策略的旧镜像。

Cerro B 槽诊断复验：在 Skyward 构建阶段加入设备专属 init 配置，启动时提供 vendor manifest SKU `pineapple`，越过 qcv 脚本的 `EACCES`。跳过对已经是 `0755` 的 VINTF 目录重复执行 chmod 后，启动推进到 service manager 查询，首次被拒的对象是 IMS 的 `IRTPService`。此时 KeyMint 尚未启动，`/data` 未挂载。

收窄 Binder 查询后，Cerro B 槽诊断版越过了 IMS 服务的 SELinux 拒绝。VINTF 片段已经写出，下一处失败是 init 拒绝由 recovery 请求重启 servicemanager（`ctl.restart=servicemanager`）。尚未启动 KeyMint，`/data` 未挂载。

Cerro B 槽预载 VINTF 实验越过了 servicemanager 重启拒绝。随后发现 `pineapple` SKU 没有专属 manifest，Gatekeeper 实际声明于默认 `/vendor/etc/vintf/manifest.xml`。与 AOSP 一致的默认 manifest 回退已经编译并在 Cerro B 槽复验。预载 Gatekeeper 后服务发现通过，随后 Binder 查询 `android.hardware.security.keymint.IKeyMintDevice/default` 被 SELinux 拒绝。

Cerro B 槽仅增加必需密钥服务的 Binder 查询权限后，启动推进到 qseecomd，等待 TEE listener 就绪超时。该组规则只用于本地诊断镜像，`/data` 仍未挂载。
当前策略下的 qseecomd 诊断显示，Skyward 创建 `/dev/socket/notify-topology` 时被拒，进程尚未执行。旧诊断镜像放宽该处权限后出现的 SIGSEGV 属于后续阶段。

Cerro B 槽 init 对照镜像按厂商 rc 注册了 qseecomd 一次性服务，等 vendor 可执行文件出现后启动。设备上服务已处于 `stopped`，没有可用的 listener，Skyward 的既有启动路径仍报 socket bind EACCES；该实验未纳入通用构建。

Cerro B 槽 init 日志确认厂商服务已成功创建 mode 0660 的 `notify-topology` 并启动 qseecomd，进程约 8 ms 后 SIGSEGV。原 recovery 按设备树将 modem 挂在 `/firmware`，普通 Android 则使用 `/vendor/firmware_mnt`，后者在诊断镜像中为空。是否与 SIGSEGV 有关尚未验证。

固件路径对照已复验。诊断镜像由 init 把只读 modem 固件映射到 `/vendor/firmware_mnt`，设备上确认该挂载点包含 `image` 和 `verinfo`。qseecomd 仍在启动后约 7 ms SIGSEGV。该映射未纳入通用构建。

Cerro 实测内核页大小为 4096。Recovery linker 的 `--list` 能解析 qseecomd 的动态库，混合使用 recovery 的 `/system/lib64` 与手机的 `/vendor/lib64`。诊断 init 尝试打开 ARM64 `exception-trace`，仅取到 SIGSEGV 退出记录，未获得故障地址或栈。

另一次诊断镜像从同一 Cerro 产品构建加入 logd、logcat 及 logd 缺失的动态库，试图读取 crash 环形缓冲区。设备上 logd 未进入 ready，logcat 未拿到崩溃内容。Recovery 和产品 runtime 的 linker/libc 构建 ID 不同，尚未确定该差异是否与 qseecomd 崩溃有关。

logd 对照确认 recovery 解包后该文件为 `rootfs:s0`、root:root、0550，而策略要求 `logd_exec` 才能从 init 进入 logd 域。诊断 rc 的 restorecon/chmod 复验未改变标签或模式，logd 仍未启动。后续可在诊断 ramdisk 中为这一文件指定准确的标签和模式。

诊断策略中加入精确的 rootfs genfscon 后复验，设备上的 logd 仍是 `rootfs:s0` 和 0550，logd 仍未进入 ready。该实验没有纳入产品策略。设备上的 qseecomd 与本机 Cerro 产品输出的 SHA-256 一致，崩溃样本来自对应的 vendor 二进制。

设备上确认 `/dev/qseecom`、`/dev/smcinvoke` 存在且为 `tee_device`。尝试用本树 strace 源码交叉构建只用于诊断的静态程序，当前被旧版 strace 与宿主交叉工具链的头文件差异阻塞，未向手机刷入跟踪镜像。
静态 strace 首轮错误的来源已确认：源码目录的 Android 预生成 `config.h` 遮蔽了交叉编译生成的头文件，且预生成的 sysctl 解码表引用宿主新 UAPI 已移除的两项。第二轮在独立源码副本中排除这些冲突，构建由 `aurora-skyward-strace-v2.service` 跟踪。
第二轮构建退出码为 0，产物确认为 AArch64 静态 ELF。尚未装入诊断镜像或在手机上验证跟踪。

PBRP/Waffle 对照显示 qseecomd 来自另一份 vendor 二进制，等待 `crypto.ready` 与 hwservicemanager，再按厂商库优先的路径启动。PBRP 镜像的 recovery 域为 permissive，未移植该策略。Cerro 的原生 ueventd 也声明 `qseecom`、`smcinvoke` 使用 `system:drmrpc 0660`，但 recovery 实测为 root:root 0600。单独恢复 `qseecom` 的声明后设备已确认权限变化，Cerro 自己的 qseecomd 仍在约 8 ms 后 SIGSEGV。静态 strace 对照服务退出码为 1，未生成跟踪文件。

Cerro B 槽后续对照：恢复 `smcinvoke` 到设备原有的 `system:drmrpc 0660` 后，未跟踪的 qseecomd 仍收到 SIGSEGV。静态 strace 在临时诊断镜像中成功跟踪到厂商进程。进程在跟踪时以 255 退出，日志显示 `/persist/data` 起初不存在。以只读方式挂载 Cerro 的 persist 后，该目录能正常打开，退出码仍是 255。诊断权限和 persist 映射未纳入产品构建。

跟踪确认 qseecomd 降权到 system 后先打开 `/dev/smcinvoke`。按设备原有配置恢复三个 TEE 节点后，该打开成功，随后 `/dev/dma_heap/qcom,qseecom` 仍拒绝访问。诊断镜像仅将这一 heap 设为 `system:system 0440` 后，qseecomd 保持运行，Skyward 越过 listener 就绪检查，后续卡在 KeyMint 未注册。现有结果来自跟踪镜像，待去掉跟踪器复验。

去掉 strace 后的真机复验仍等不到 listener。目标 heap 权限已生效，因此跟踪版的 qseecomd 存活不能作为原生启动通过的证据。

不带 strace 的同域 exec 启动器在 Cerro B 槽使 qseecomd 保持运行。新增可重放的 `init_managed_key_services` 配置后，Skyward 等待其已注册属性，并越过此前错误清空该属性导致的失败。直启 KeyMint 得到 EACCES。改用厂商 init 用户和组启动 KeyMint 后，qseecomd 仍运行，但 KeyMint 已停止且未注册，`/data` 仍未挂载。该 init 服务配置仅在诊断镜像中验证。

KeyMint 原生启动约 3 ms 后 SIGSEGV，同域 exec 对照改为退出码 1。设备 linker 的 `--list` 指出 recovery 缺 `libvndksupport.so`，补入同一 Cerro 产品产物后，linker 继续指出缺少其依赖 `libdl_android.so`。VINTF 能识别 KeyMint，qseecomd 仍在运行，`/data` 未挂载。

补入同一 Cerro 产品的 bootstrap `libdl_android.so` 后，真机 linker 能解析 KeyMint 依赖，KeyMint 在回收测试中注册了 IKeyMintDevice、ISecureClock、ISharedSecret 和远程配置接口。Gatekeeper 的 `libqtigatekeeper.so` 位于 `/vendor/lib64/hw`。加入该搜索目录后，linker 能解析其依赖，但让 init 启动 Gatekeeper 的对照仍在等注册时超时。qseecomd 和 KeyMint 保持运行，`/data` 尚未挂载。

Gatekeeper 启动日志显示 init 进入服务后约 3 ms 内以 1 退出，VINTF 声明已被 servicemanager 识别。带 `LD_LIBRARY_PATH=/system/lib64:/vendor/lib64:/vendor/lib64/hw` 的 adb shell linker 对照能解析依赖。init 对照仍失败，下一步核实启动器交给 Gatekeeper 的有效库搜索路径。

同域启动器在执行 Gatekeeper 前设置库搜索路径后，Cerro B 槽复验越过了注册超时。随后使用 AOSP recovery 自带的 Qualcomm BootControl 服务，qseecomd、KeyMint、Gatekeeper 和 BootControl 均保持运行。此时解密首个失败点为向 ISharedSecret 发出 Binder 调用时驱动拒绝请求。补入 recovery 与 Qualcomm KeyMint 之间的 Binder 权限后，诊断镜像在 Enforcing 下启动并恢复 ADB，四个服务仍在运行。Skyward 在进入解密页时才尝试打开 userdata，待触发后验证该调用及实际挂载。

为从电脑触发解密页，另生成一份仅用于本机的 Enforcing 诊断镜像，临时允许 ADB shell 写入 input 设备。Cerro fastbootd 确认 B 槽并成功写入 `recovery_b`。随后 fastbootd 返回 `Unable to reboot to recovery` 并关闭 USB，电脑看不到 ADB 或 fastboot。AOSP 的该命令依赖当前 recovery 的控制 socket，失败时也会关闭 transport，不能从该返回值判断新镜像能否启动。

2026-11-23 用户真机确认当前版本触摸振动已恢复。WLAN 已自动校准并连接，设备出现 wlan0 默认路由。

维护功能与验收集中记录在 [Skyward 维护功能](20261123-skyward-maintenance.md)。

## 刷入输出、Wi-Fi 保存和 MD3E 键盘

- OTA 和脚本刷入界面保留安装阶段、进度、结果和更新器通过 `ui_print` 发送的消息。引擎 stderr 和脚本普通输出仍写入各自诊断日志。
- Wi-Fi 在成功配置 DHCP 地址后保存最近一次手动连接。重新打开 Wi-Fi 时尝试这个网络，失败后仍可扫描并手动选择。凭据保存在 `/metadata/skyward/wlan.json`，使用仅所有者可访问的临时文件原子替换。凭据没有加密。旧版本没有该文件时仍正常扫描。
- MD3E 的字母键盘参考 AOSP LatinIME 的底行比例和按键层次，调整空格、功能键、字形和间距比例。MIUIX 使用原有样式。

真机验收需覆盖输入与删除、两套主题、Wi-Fi 开关和重启后重连，以及连接失败后手动改选。

Cerro B 槽本轮单独构建 `recoveryimage`，AVB 校验与镜像内 ELF 对比通过。使用 fastbootd 备份后刷入 `recovery_b`，重新引导后通过 ADB 核对运行 ELF 与构建一致。新版 `adb root` 成功，临时文件系统挂载、写入及卸载通过。尚未完成 Wi-Fi 重连、键盘交互和刷入日志的真机验收。TWRP 专用命令、备份流协议和蜂窝拨号仍缺。

## 跨系统解密加固、错误隔离与刷机警告放行

- **跨系统 `/data` 挂载与解密**（仍仅需类原生设备树）：
  - `scripts/generate-skyward-config.py` 在 staging 阶段剥离 recovery 属性文件中的 `ro.build.version.release`、`ro.build.version.security_patch`、`ro.vendor.build.security_patch`，避免 `init` 固化构建期旧值导致换到其他系统时 `adopt_installed_version()` 被拒；同时写入 `ro.ota.allow_downgrade=true` 供用户显式忽略降级警告时放行 `update_engine_sideload`。
  - `locksettings.rs` / `keystore2.rs` 在检测到非空 `-wal` 文件时，将 SQLite 数据库及 WAL/SHM 复制到临时目录回放后再只读查询，避免 `immutable=1` 忽略未 checkpoint 的密码/密钥变更且不写原 `/data`。
  - `fscrypt.rs` / `encryption.rs` 兼容 `wrappedkey_v1`；`data.rs` / `decrypt.rs` 对 vendor fstab 声明加密但实际为明文文件系统（如 DFE）的场景增加明文探测回退，次要用户解密失败不阻塞主用户；`secure.rs` 的 APEX 加载失败改为降级记录而不阻断服务发现；`main.rs` 的 `bring_up` 与 `adopt_installed_version` 逐阶段隔离错误。
- **错误隔离与防挂死**：
  - `skyward-sys` 新增 `record_error()`，将非致命错误与全局 panic hook 输出同步写入 `/skyward/run/errors.log`、`/skyward/run/recovery.log` 和 `/dev/kmsg`。
  - `ui.rs` 主循环对 `begin()`、`Sleeper`、`uevent::Listener` 及 `turn()` 内各子系统回调做逐项错误隔离与 `catch_unwind` 防护，出错时记录日志并在界面提示，不中断其他功能使用。
- **刷机拦截增加“忽略警告并继续”**：
  - `skyward-install` 与 `skyward-ui` 为可覆盖的策略警告（OTA 时间戳降级、安全补丁降级、设备代号/序列号不匹配、低电量、未合并 VAB 快照、脚本 zip 未签名/签名未通过）新增交互式 `Event::Warning` / `Install::Warning` 危险确认滑块，允许用户显式忽略警告继续执行或返回取消（无人值守的 `Origin::Asked` 仍保持硬拒绝）。
- **验证**：2026-12-05 通过 `scripts/test-skyward-config.py`（10/10）、`fetch-skyward.sh` 从上游干净重放、`skyward-sys` / `skyward-crypto` / `skyward-install` / `skyward-ui` / `skyward` 宿主单元测试全通过，以及 `cerro` `arm64` release 交叉编译（退出码 0，日志 `logs/builds/auroralynx-hardening-arm64.log`）。上述改动尚未进行实机跨 ROM 解密与降级刷写验收。
