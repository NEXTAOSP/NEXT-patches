# AuroraLynx 助手（OpenAI 兼容接口）

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入 Skyward 补丁；主机单元测试通过；真机未验收 |
| 日期 | 2026-11-24 |
| 开关 | `--skyward` |
| 上游基线 | kirklin/skyward `43ec6da19402cf344b966bbb8c85c04fd2ffdcad` |

Recovery 里不跑浏览器。用户在助手页填写自己的 OpenAI 兼容接口，模型读一份写死在镜像里的说明，知道自己在 AuroraLynx Recovery，然后可以用工具看设备状态、列目录，或用 `sh -c` 执行任意命令。

## 用户能看到什么

高级页、设置的调试列表和搜索里多一行「助手」。页上填写 API 地址、模型和密钥，下面是对话。地址会补成 `.../v1/chat/completions`。密钥打点显示，和地址、模型一起写入 recovery 设置文件。

发给模型的系统说明在 `crates/skyward-ui/agent.md`。工具有三个：`device_status`、`list_dir`、`run`。`run` 没有命令白名单。命令输出截到 32 KiB，60 秒无结束则杀掉。

## 不做什么

- 不在 recovery 里跑浏览器或本机模型。
- 不把 ZIP/IMG 内容上传给接口，只传对话、文件名和命令输出。
- 中文输入仍受 recovery 键盘限制，和终端、VNC 一样。
- 没有单独的刷机确认卡。模型要刷就直接跑命令。

## 接入

| 角色 | 路径 |
|------|------|
| 补丁 | `vendor/auroraos/skyward-devices/patches/0128-auroralynx-openai-agent.patch` |
| 重放 | `scripts/fetch-skyward.sh` |
| 实现 | 补丁里的 `crates/skyward-ui/src/agent.rs` 和 `crates/skyward-ui/agent.md` |
| HTTP | 已有的 `skyward-net` ureq 客户端。当前用 8.8.8.8 / 1.1.1.1 做 DNS |

## 验证

在补丁打进的 Skyward 树上：

```bash
cargo test -p skyward-ui --offline --lib
```

2026-11-24 主机结果：384 项通过，其中包含地址拼接、工具 JSON、本机 `list_dir`/`echo`，以及字体覆盖助手页文案。没有刷机，没有连过真实 API。

2026-11-27，0144 增加供应商配置列表，保存接口地址、模型及密钥。相同地址和模型保存时更新该项，可切换、删除或清空表单新增。沿用原有当前配置字段，旧设置兼容读取。401 项 UI 主机测试含多个配置序列化和恢复验证通过。新版镜像尚未生成。
