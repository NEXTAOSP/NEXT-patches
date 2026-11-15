# Aurora 后台传输设备测试

`AuroraTransferTests` 对 `AuroraInterconnect` 进行 instrumentation 测试。队列测试使用应用缓存中的独立临时目录，不读写真实任务日志；发布测试使用内存 transport，不连接个人云或 ZeroTier。

- `TransferQueueTest`：暂停后拒绝旧结果、重试 ID 更新、进程重建恢复、暂停/取消保留、配置隔离、损坏日志保留、忘记配对后拒绝旧结果。
- `TransferQueueTest` 另覆盖文件周期计划：任务与截止时间同时保存、重启后不重复入队、遗漏多轮只补一次、暂停/启用/移除影响当前尝试、失败任务阻止新周期、v1 日志迁移、清理历史不重置截止时间、重复/非法计划拒绝、容量满时保留到期状态、计划不能引用另一文件任务。
- `TransferQueueTest` 另覆盖生成源：精确标识/快照类型、拒绝未知源、v2 计划升级、旧版本拒绝伪造源、固定捕获重试及下周期重采集、取消后拒绝旧线程写入、暂停保留/无主清理、空/超限捕获、读取捕获不访问 ContentResolver。
- `CloudPublicationTest` 另覆盖上传确认字节回调和回调中断后禁止发布。
- `CloudPublicationTest` 另覆盖下载：断网后重建客户端只取缺块、损坏本地数据/认证回执、半回执、错误密钥、空文件、远程密文损坏、中断后重试、清理暂存。使用独立临时目录；未执行前不能宣称这些用例通过。
- `CloudPublicationTest`：发布成功后丢失响应，重试相同内容保持同一快照；改变源内容创建新快照；篡改发布日志在提交前拒绝；解密恢复验证原始字节。

源码准备脚本会一并复制测试模块。等功能移植结束后，按项目要求在 Codex 外资源受限的后台编译进程构建 `AuroraInterconnect AuroraTransferTests`，核对设备与产物后安装测试包并运行：

```sh
adb shell am instrument -w org.auroraaosp.interconnect.tests/androidx.test.runner.AndroidJUnitRunner
```

上述设备测试当前未构建、未执行。主机 Python 测试可独立运行，无需 Android 编译：

```sh
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover \
  -s vendor/auroraos/interconnect/cloud -p 'test_*.py' -v
```

另外需实测系统设置/主屏及锁屏静态壁纸计划、动态壁纸的明确失败及更换为静态后的重试、采集后改变内容的断网重试、暂停/取消捕获清理，以及通知授权/拒绝、锁屏隐私、点按任务入口、进程终止后通知清理及确认字节与重用块的区别，以及小时级周期检查与 6/24/168 小时计划、低电量、时钟前后调整、队列满后恢复、文件提供方删除/替换源文件、启动与应用更新广播，以及 JobScheduler 停止/恢复、进程退出、手机重启、文件提供方撤销授权、忘记配对、活动任务暂停/取消、ZeroTier 断线和地址变化、服务器满盘与损坏响应。暂停/取消不保证撤回已发布快照；发布前源文件应保持不变。不要用这些内存/队列测试宣称整个后台网络通路已通过。
