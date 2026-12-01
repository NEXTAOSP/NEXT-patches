# Shinkai 应用归档与 Aurora 个人云桥接

目的：为系统内置 Aurora 互联提供应用 APK、CE/DE 和外部数据备份及恢复，使用 `.vbak` 归档复用个人云的加密传输。功能状态与剩余任务统一记录在 [互联计划](../../../docs/AURORA-INTERCONNECT.md)。

## 来源与基线

保留 Shinkai 源文件中的上游许可证与署名。来源固定版本：

- frameworks/base：`898a2c95d0f675759e65f224e9f483a8b2aaa209`
- frameworks/native：`868990d92d7e23ed32087b1378602729f0f32e25`
- system/sepolicy：`0b1fc964ae0203147328228f9e8e31370c4e9645`

目标为 `series.json` 指定的 uwuAOSP 17.0.181 三个仓库提交。该系列增补现有 first-five 功能，不替换整棵 framework。修改位于 30 个文件（base 24、native 3、policy 3）。Aurora 侧增补异步归档 ID 回调、受权限保护的流读取/导入 API、归档校验、设备管理保护和 CE/DE 单组件回滚。

## 重放与准备

在项目根目录执行：

```sh
python3 scripts/apply-uwu-app-backup.py check
python3 scripts/apply-uwu-app-backup.py apply
python3 scripts/apply-uwu-app-backup.py check --require-applied
python3 scripts/test-uwu-app-backup-replay.py
python3 scripts/apply-uwu-first-five.py check
```

`check` 接受可应用或已应用状态；`--require-applied` 则要求所有补丁已经应用。脚本先对所有仓库检查固定基线和上下文，再更改文件；重复应用无改动，失败时回撤已执行的步骤。它与 first-five 共用源码树锁，不并行执行两个脚本。已有冲突会明确失败，不覆盖用户改动。

准备 libzt 产物后再执行 `bash scripts/prepare-uwu-interconnect.sh SDK目录`。脚本要求上述三个仓库补丁均已应用，并验证 arm64-v8a / x86_64 JNI 产物；应用、JNI 和特权权限 XML 安装在 system_ext。应用使用平台隐藏 API 与平台签名。普通侧载 APK 无法获得这些系统能力。

移除时先撤销消费此接口的 Aurora 互联产品配置/模块，再执行：

```sh
python3 scripts/apply-uwu-app-backup.py revert
```

`revert` 对目标文件有额外修改时会拒绝移除并保留原文件。移除源码补丁不删除设备上的备份数据。

## 接口与数据

- `backupPackages` 返回操作 token；`onPackageBackupCreated` 返回实际归档记录与 ID。
- `openBackup` 将 installd 文件经 system_server 可靠管道提供给特权客户端，未向应用开放 installd FD 权限。
- `importBackup` 只接受普通文件；验证清单、用户、体积、口令和内容后通过 installd 原子发布。同 ID 不同内容拒绝覆盖。
- 服务权限为 `APP_DATA_BACKUP` 和 `APP_DATA_RESTORE`；跨用户还需完整跨用户权限。备份/恢复需要用户已解锁，系统及活动设备管理应用不可恢复。
- 暂存区 `/data/system/app_backup_staging` 使用独立 SELinux 类型。禁止改为让 installd 写通用 `system_data_file`。
- 归档路径为 `/data/media/<userId>/AppDataBackup/<id>.vbak`。云恢复不会自动删除本地归档。

## 验收与当前限制

已做重放回归和 Java 语法/资源检查；尚未编译 Android、native 或 SELinux，尚无真机证据。后续编译须按项目要求在 Codex 外独立后台进程运行。

真机需覆盖：新建与已有应用、split APK、相同/不同签名、口令错误、缺损/超限/重复归档、锁定与不同用户、活动设备管理应用、取消、断网、磁盘满、重启、CE/DE 回滚及失败后的再次恢复。检查 libzt 与云端链路并行运行。

当前 CE/DE 仅各自组件回滚，APK、外部数据、权限及其他元数据不构成整个恢复操作的原子事务。回滚失败会保留并记录快照 ID。外部数据可能部分写入，硬件密钥与登录凭据不保证迁移。尚需审查流读取阻塞、目录并发替换、其他设备策略限制，及跨版本行为；当前拒绝归档来源用户与目标用户 ID 不同的恢复。

2026-11-15 追加审查：失败的 tar 组件会删除残留文件，不把残缺组件混入部分备份；空 tar 保留以正确恢复空数据目录。恢复前统一校验所请求的 tar，缺少 base APK 时拒绝跳过签名核验。安装等待限制为五分钟并响应取消；已提交的 APK 安装无法保证随取消撤回，仍不能将恢复描述为整个操作原子回滚。归档读取核验格式版本、UTF-8/单对象头、压缩结尾及额外数据，并限制加密帧大小和数量。归档加密不构成来源信任，不据此允许自动降级或恢复特殊访问 AppOps；特殊访问需用户重新授权。上述新增路径待编译和行为测试。

Android 本地入口为 `ApplicationArchivesActivity`，由 Aurora 互联主页进入，使用与个人云相同的系统 API。支持多选备份、本地列表、口令/覆盖确认、SAF 导入导出、删除及取消，无需云配对。此界面位于根仓库的 `vendor/auroraos/interconnect/zerotier/`，由准备脚本复制，不属于 framework 补丁本身。
